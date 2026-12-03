package com.example.eduhub.enrollment.application;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.ConstraintNames;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentErrorCode;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import javax.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 수강 신청 (FR-04, FR-05). 정원을 바꾸는 경로이므로 회차 행 하나를 비관적 락으로 잡고 처리한다 (NFR-01).
 *
 * <p>검사 순서: 회차 존재, 신청 가능 여부(SESSION_CLOSED, SESSION_STARTED), 중복 신청(확정·대기·수료, ALREADY_ENROLLED,
 * D-29). 그 뒤 자리가 있으면 확정(CONFIRMED), 없으면 대기(WAITING)로 등록하고 대기 순번을 돌려준다 (FR-05, D-18).
 *
 * <p>취소(cancel)는 본인 신청만, 회차 락 안에서 상태를 다시 읽고 검사한 뒤 처리하며, 확정자가 취소하면 대기 순서대로 자리를 채운다 (FR-06, D-19,
 * D-22).
 */
@Service
@Transactional
public class EnrollmentCommandService {

  /** 자리를 차지하는 신청 상태. 수료자도 포함한다 (D-29). DB 유니크 인덱스 조건과 같아야 한다. */
  private static final List<EnrollmentStatus> SEAT_HOLDING_STATUSES =
      Arrays.asList(
          EnrollmentStatus.CONFIRMED, EnrollmentStatus.WAITING, EnrollmentStatus.COMPLETED);

  private static final String ACTIVE_UNIQUE_CONSTRAINT = "ux_enrollment_session_employee_active";

  private final CourseSessionRepository courseSessionRepository;
  private final EnrollmentRepository enrollmentRepository;
  private final Clock clock;
  private final WaitlistPromotion waitlistPromotion;
  private final EntityManager entityManager;

  public EnrollmentCommandService(
      CourseSessionRepository courseSessionRepository,
      EnrollmentRepository enrollmentRepository,
      Clock clock,
      WaitlistPromotion waitlistPromotion,
      EntityManager entityManager) {
    this.courseSessionRepository = courseSessionRepository;
    this.enrollmentRepository = enrollmentRepository;
    this.clock = clock;
    this.waitlistPromotion = waitlistPromotion;
    this.entityManager = entityManager;
  }

  /** employeeId는 컨트롤러가 토큰에서 꺼내 넘긴다(D-13). */
  public EnrollmentResponse enroll(Long sessionId, Long employeeId) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(
                () ->
                    new BizException(GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + sessionId));
    session.ensureEnrollable(LocalDate.now(clock));

    if (enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
        sessionId, employeeId, SEAT_HOLDING_STATUSES)) {
      throw alreadyEnrolled(sessionId, employeeId);
    }

    // 자리가 있으면 확정, 없으면 대기 (FR-05, D-18). 락 안이라 hasSeat 판단과 증가 사이에 끼어들 수 없다.
    LocalDateTime now = LocalDateTime.now(clock);
    boolean seat = session.hasSeat();
    Enrollment enrollment;
    if (seat) {
      session.increaseConfirmed();
      enrollment = Enrollment.confirmed(session, employeeId, now);
    } else {
      enrollment = Enrollment.waiting(session, employeeId, now);
    }

    try {
      Enrollment saved = enrollmentRepository.saveAndFlush(enrollment);
      if (seat) {
        return EnrollmentResponse.from(saved);
      }
      // 대기 순번은 같은 락 안에서 센다 (D-15). 순번 = 앞선 대기 건수 + 1.
      long ahead =
          enrollmentRepository.countWaitingAhead(sessionId, saved.getCreatedAt(), saved.getId());
      return EnrollmentResponse.from(saved, (int) ahead + 1);
    } catch (DataIntegrityViolationException e) {
      // 활성 신청 유니크 제약에 걸린 경우만 중복 신청으로 본다 (FR-04, D-08). 다른 제약은 전역 핸들러가 409로 바꾼다.
      if (isActiveEnrollmentUniqueViolation(e)) {
        throw alreadyEnrolled(sessionId, employeeId);
      }
      throw e;
    }
  }

  /**
   * 신청 취소 (FR-06, D-19, D-22). 남의 신청은 존재 여부를 숨기려고 없는 신청과 같은 404로 답한다.
   *
   * <p>회차 행 락을 잡은 뒤 신청을 다시 읽어 최신 상태로 판단한다. 검사(취소 가능 상태, 회차 마감)를 모두 끝낸 뒤에 상태를 바꾼다. 확정자가 취소하면 자리를 비우고
   * 대기 순서대로 채운다.
   */
  public EnrollmentResponse cancel(Long enrollmentId, Long employeeId) {
    Enrollment enrollment =
        enrollmentRepository
            .findById(enrollmentId)
            .filter(e -> e.getEmployeeId().equals(employeeId))
            .orElseThrow(
                () ->
                    new BizException(
                        GeneralErrorCode.NOT_FOUND, "신청을 찾을 수 없습니다. id=" + enrollmentId));

    // 프록시의 id만 읽으므로 회차를 로딩하지 않는다.
    Long sessionId = enrollment.getSession().getId();
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(
                () ->
                    new BizException(GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + sessionId));

    // 락 대기 중에 다른 트랜잭션이 이 신청을 취소·승급했을 수 있으므로 DB에서 다시 읽는다.
    // 전제: 이 메서드보다 앞서 같은 트랜잭션에서 회차 엔티티를 로딩하면 락 이전 값이 남는다 — 회차는 findByIdForUpdate로 처음 로딩해야 한다.
    entityManager.refresh(enrollment);

    enrollment.ensureCancellable();
    session.ensureCancellable(LocalDate.now(clock));

    EnrollmentStatus previous = enrollment.cancel();
    if (previous == EnrollmentStatus.CONFIRMED) {
      session.decreaseConfirmed();
      waitlistPromotion.fill(session);
    }
    enrollmentRepository.flush();
    return EnrollmentResponse.from(enrollment);
  }

  private static boolean isActiveEnrollmentUniqueViolation(DataIntegrityViolationException e) {
    return ACTIVE_UNIQUE_CONSTRAINT.equalsIgnoreCase(ConstraintNames.of(e));
  }

  private static BizException alreadyEnrolled(Long sessionId, Long employeeId) {
    return new BizException(
        EnrollmentErrorCode.ALREADY_ENROLLED,
        "이미 신청한 회차입니다. sessionId=" + sessionId + ", employeeId=" + employeeId);
  }
}

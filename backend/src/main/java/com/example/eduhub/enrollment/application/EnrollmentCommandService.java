package com.example.eduhub.enrollment.application;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.common.error.NotFoundException;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 수강 신청 (FR-04). 정원을 바꾸는 경로이므로 회차 행 하나를 비관적 락으로 잡고 처리한다 (NFR-01).
 *
 * <p>검사 순서: 회차 존재, 신청 가능 여부(SESSION_CLOSED, SESSION_STARTED), 중복 신청(ALREADY_ENROLLED),
 * 정원(SESSION_FULL). 정원이 차면 거절한다. 대기 등록은 이 작업 범위가 아니다 (D-05~D-07).
 */
@Service
@Transactional
public class EnrollmentCommandService {

  private static final List<EnrollmentStatus> ACTIVE_STATUSES =
      Arrays.asList(EnrollmentStatus.CONFIRMED, EnrollmentStatus.WAITING);

  private final CourseSessionRepository courseSessionRepository;
  private final EnrollmentRepository enrollmentRepository;
  private final Clock clock;

  public EnrollmentCommandService(
      CourseSessionRepository courseSessionRepository,
      EnrollmentRepository enrollmentRepository,
      Clock clock) {
    this.courseSessionRepository = courseSessionRepository;
    this.enrollmentRepository = enrollmentRepository;
    this.clock = clock;
  }

  /** TODO(NFR-03): 인증 도입 시 employeeId를 요청 값이 아니라 인증 정보에서 얻는다. */
  public EnrollmentResponse enroll(Long sessionId, Long employeeId) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(() -> new NotFoundException("회차를 찾을 수 없습니다. id=" + sessionId));
    session.ensureEnrollable(LocalDate.now(clock));

    if (enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
        sessionId, employeeId, ACTIVE_STATUSES)) {
      throw alreadyEnrolled(sessionId, employeeId);
    }

    session.increaseConfirmed();

    try {
      Enrollment saved =
          enrollmentRepository.saveAndFlush(
              new Enrollment(session, employeeId, LocalDateTime.now(clock)));
      return EnrollmentResponse.from(saved);
    } catch (DataIntegrityViolationException e) {
      // 유니크 제약(활성 신청 중복)에 걸린 경우도 같은 오류로 본다 (D-06).
      throw alreadyEnrolled(sessionId, employeeId);
    }
  }

  private static ConflictException alreadyEnrolled(Long sessionId, Long employeeId) {
    return new ConflictException(
        "ALREADY_ENROLLED", "이미 신청한 회차입니다. sessionId=" + sessionId + ", employeeId=" + employeeId);
  }
}

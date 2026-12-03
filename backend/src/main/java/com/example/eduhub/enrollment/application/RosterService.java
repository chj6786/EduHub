package com.example.eduhub.enrollment.application;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.enrollment.domain.CompletionFailure;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import com.example.eduhub.enrollment.domain.RosterRow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회차 명단 조회와 수료 처리 (FR-08). 수료는 회차 행 락 안에서 처리하고(NFR-01) 확정 인원 카운터는 바꾸지 않는다 (D-26).
 *
 * <p>회차 시작일·상태와 관계없이(시작 전·종료된 회차 포함) 확정자를 수료 처리할 수 있다 (D-36).
 */
@Service
public class RosterService {

  private final CourseSessionRepository courseSessionRepository;
  private final EnrollmentRepository enrollmentRepository;

  public RosterService(
      CourseSessionRepository courseSessionRepository, EnrollmentRepository enrollmentRepository) {
    this.courseSessionRepository = courseSessionRepository;
    this.enrollmentRepository = enrollmentRepository;
  }

  /** 회차 조회, 과정 제목 지연 로딩, 명단 조회 (FR-08, D-27). 락 없음. */
  @Transactional(readOnly = true)
  public RosterResponse roster(Long sessionId) {
    CourseSession session =
        courseSessionRepository
            .findById(sessionId)
            .orElseThrow(
                () ->
                    new BizException(GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + sessionId));
    String courseTitle = session.getCourse().getTitle();

    List<RosterEntry> confirmed = new ArrayList<RosterEntry>();
    List<RosterEntry> waiting = new ArrayList<RosterEntry>();
    for (RosterRow row : enrollmentRepository.findRoster(sessionId)) {
      RosterEntry entry = RosterEntry.from(row);
      if (entry.getStatus() == EnrollmentStatus.WAITING) {
        waiting.add(entry);
      } else {
        confirmed.add(entry);
      }
    }
    return new RosterResponse(
        session.getId(),
        courseTitle,
        session.getStartDate(),
        session.getPlace(),
        session.getCapacity(),
        session.getConfirmedCount(),
        session.getStatus(),
        confirmed,
        waiting);
  }

  /** 여러 명을 수료 처리한다. 되는 사람만 처리하고 안 되는 사람은 사유를 돌려준다 (FR-08, D-25, D-36). */
  @Transactional
  public CompletionResult complete(Long sessionId, CompletionRequest request) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(sessionId)
            .orElseThrow(
                () ->
                    new BizException(GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + sessionId));
    // D-36: 회차 시작일·상태와 관계없이 확정자를 수료 처리한다.

    Set<Long> employeeIds = new LinkedHashSet<Long>(request.getEmployeeIds());
    Map<Long, Enrollment> byEmployee = new HashMap<Long, Enrollment>();
    for (Enrollment enrollment : enrollmentRepository.findForCompletion(sessionId, employeeIds)) {
      // 유니크 인덱스(확정·대기·수료)로 직원당 행은 최대 1개다 (D-29). 중복이면 정합성 위반이므로 조용히 고르지 않고 드러낸다.
      Enrollment previous = byEmployee.put(enrollment.getEmployeeId(), enrollment);
      if (previous != null) {
        throw new BizException(
            GeneralErrorCode.INTERNAL_ERROR,
            "같은 회차에 직원의 자리 차지 신청이 둘 이상입니다. sessionId="
                + sessionId
                + ", employeeId="
                + enrollment.getEmployeeId());
      }
    }

    List<Long> completed = new ArrayList<Long>();
    List<CompletionResult.Failure> failed = new ArrayList<CompletionResult.Failure>();
    for (Long employeeId : employeeIds) {
      Enrollment enrollment = byEmployee.get(employeeId);
      Optional<CompletionFailure> failure =
          enrollment == null ? Optional.of(CompletionFailure.NOT_ENROLLED) : enrollment.complete();
      if (failure.isPresent()) {
        failed.add(new CompletionResult.Failure(employeeId, failure.get()));
      } else {
        completed.add(employeeId);
      }
    }
    return new CompletionResult(completed, failed);
  }
}

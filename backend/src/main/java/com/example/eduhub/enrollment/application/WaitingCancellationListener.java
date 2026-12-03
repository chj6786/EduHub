package com.example.eduhub.enrollment.application;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.course.domain.SessionClosedEvent;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회차가 종료되면 그 회차의 대기자를 모두 취소한다 (FR-06, D-23).
 *
 * <p>종료 트랜잭션 안에서 동기로 실행되어 종료와 대기자 취소가 함께 커밋·롤백된다. 확정자는 그대로 두므로 confirmed_count는 바뀌지 않는다. 트랜잭션 밖 호출은
 * MANDATORY로 막는다.
 *
 * <p>발행자는 반드시 같은 회차를 findByIdForUpdate로 먼저 잠가야 한다. 재잠금은 행 락만 보장하며, 이미 로딩된 엔티티의 lost update는 막지 못한다
 * (NFR-01).
 */
@Component
public class WaitingCancellationListener {

  private final CourseSessionRepository courseSessionRepository;
  private final EnrollmentRepository enrollmentRepository;

  public WaitingCancellationListener(
      CourseSessionRepository courseSessionRepository, EnrollmentRepository enrollmentRepository) {
    this.courseSessionRepository = courseSessionRepository;
    this.enrollmentRepository = enrollmentRepository;
  }

  @EventListener
  @Transactional(propagation = Propagation.MANDATORY)
  public void on(SessionClosedEvent event) {
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(event.getSessionId())
            .orElseThrow(
                () ->
                    new BizException(
                        GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + event.getSessionId()));
    for (Enrollment waiting : enrollmentRepository.findAllWaiting(session.getId())) {
      waiting.cancel();
    }
  }
}

package com.example.eduhub.enrollment.application;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.course.domain.SessionCapacityIncreasedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 정원이 늘면 대기자를 승급한다 (FR-06, D-20).
 *
 * <p>updateSession의 회차 락 트랜잭션 안에서만 호출된다(D-21). 동기 리스너라 정원 변경과 승급이 함께 커밋·롤백된다. 트랜잭션 밖 호출은 MANDATORY로
 * 막는다.
 *
 * <p>발행자는 반드시 같은 회차를 findByIdForUpdate로 먼저 잠가야 한다. 재잠금은 행 락만 보장하며, 이미 로딩된 엔티티의 lost update는 막지 못한다
 * (NFR-01).
 */
@Component
public class WaitlistPromotionListener {

  private final CourseSessionRepository courseSessionRepository;
  private final WaitlistPromotion waitlistPromotion;

  public WaitlistPromotionListener(
      CourseSessionRepository courseSessionRepository, WaitlistPromotion waitlistPromotion) {
    this.courseSessionRepository = courseSessionRepository;
    this.waitlistPromotion = waitlistPromotion;
  }

  @EventListener
  @Transactional(propagation = Propagation.MANDATORY)
  public void on(SessionCapacityIncreasedEvent event) {
    // 발행자가 이미 잡은 락이라 같은 인스턴스가 돌아온다. 재잠금은 행 락만 보장하며 발행자의 선잠금을 대신하지 않는다 (NFR-01).
    CourseSession session =
        courseSessionRepository
            .findByIdForUpdate(event.getSessionId())
            .orElseThrow(
                () ->
                    new BizException(
                        GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + event.getSessionId()));
    waitlistPromotion.fill(session);
  }
}

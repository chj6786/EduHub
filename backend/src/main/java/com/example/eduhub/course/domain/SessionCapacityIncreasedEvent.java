package com.example.eduhub.course.domain;

/** 회차 정원이 늘었음을 알리는 이벤트. 회차 행 락을 잡은 트랜잭션 안에서 발행된다 (FR-06, D-20). */
public class SessionCapacityIncreasedEvent {

  private final Long sessionId;

  public SessionCapacityIncreasedEvent(Long sessionId) {
    this.sessionId = sessionId;
  }

  public Long getSessionId() {
    return sessionId;
  }
}

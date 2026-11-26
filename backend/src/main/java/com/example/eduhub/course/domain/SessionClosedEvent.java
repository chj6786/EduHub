package com.example.eduhub.course.domain;

/** 회차가 종료됐음을 알리는 이벤트. 회차 행 락을 잡은 트랜잭션 안에서 발행된다 (FR-06, D-23). */
public class SessionClosedEvent {

  private final Long sessionId;

  public SessionClosedEvent(Long sessionId) {
    this.sessionId = sessionId;
  }

  public Long getSessionId() {
    return sessionId;
  }
}

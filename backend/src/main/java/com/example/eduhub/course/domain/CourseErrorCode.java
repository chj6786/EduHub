package com.example.eduhub.course.domain;

import com.example.corp.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** FR-03, FR-04: 과정·회차 오류 코드. 기존 code 문자열은 프론트 호환을 위해 유지한다. */
public enum CourseErrorCode implements ErrorCode {
  COURSE_CLOSED(HttpStatus.CONFLICT, "종료된 과정입니다."),
  SESSION_CLOSED(HttpStatus.CONFLICT, "종료된 회차입니다."),
  SESSION_STARTED(HttpStatus.CONFLICT, "이미 시작했거나 오늘 시작하는 회차입니다."),
  SESSION_START_DATE_LOCKED(HttpStatus.CONFLICT, "이미 시작한 회차의 시작일은 바꿀 수 없습니다."),
  CAPACITY_BELOW_CONFIRMED(HttpStatus.CONFLICT, "정원을 확정 인원보다 작게 줄일 수 없습니다.");

  private final HttpStatus status;
  private final String message;

  CourseErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String message() {
    return message;
  }
}

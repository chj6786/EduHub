package com.example.eduhub.enrollment.domain;

import com.example.corp.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** FR-05, FR-06: 수강 신청 오류 코드. 기존 code 문자열은 프론트 호환을 위해 유지한다. */
public enum EnrollmentErrorCode implements ErrorCode {
  ALREADY_ENROLLED(HttpStatus.CONFLICT, "이미 신청한 회차입니다."),
  NOT_CANCELLABLE(HttpStatus.CONFLICT, "취소할 수 없는 신청입니다.");

  private final HttpStatus status;
  private final String message;

  EnrollmentErrorCode(HttpStatus status, String message) {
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

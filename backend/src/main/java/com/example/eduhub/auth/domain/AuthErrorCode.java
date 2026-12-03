package com.example.eduhub.auth.domain;

import com.example.corp.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** NFR-03: 인증 오류 코드. 기존 code 문자열은 프론트 호환을 위해 유지한다. */
public enum AuthErrorCode implements ErrorCode {
  INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "사번 또는 비밀번호가 올바르지 않습니다."),
  UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다.");

  private final HttpStatus status;
  private final String message;

  AuthErrorCode(HttpStatus status, String message) {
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

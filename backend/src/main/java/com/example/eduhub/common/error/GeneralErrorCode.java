package com.example.eduhub.common.error;

import com.example.corp.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 도메인에 속하지 않는 공통 오류 코드(OPS-07). 기존 code 문자열은 프론트 호환을 위해 그대로 유지한다. 새 code부터 "도메인_의미" 형식을 쓴다. */
public enum GeneralErrorCode implements ErrorCode {
  /** 요청한 리소스가 없다. */
  NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 대상을 찾을 수 없습니다."),
  /** 정합성 위반 등 서버 내부 오류. 상세 메시지는 응답에 노출하지 않는다. */
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했습니다.");

  private final HttpStatus status;
  private final String message;

  GeneralErrorCode(HttpStatus status, String message) {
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

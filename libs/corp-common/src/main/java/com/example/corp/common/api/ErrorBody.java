package com.example.corp.common.api;

/** 응답의 오류 본문. */
public final class ErrorBody {

  private final String code;
  private final String message;

  public ErrorBody(String code, String message) {
    this.code = code;
    this.message = message;
  }

  public String code() {
    return code;
  }

  public String message() {
    return message;
  }

  public String getCode() {
    return code;
  }

  public String getMessage() {
    return message;
  }
}

package com.example.corp.common.api;

import com.example.corp.common.error.ErrorCode;

/** 표준 응답 래퍼. */
public final class ApiResponse<T> {

  private final boolean success;
  private final T data;
  private final ErrorBody error;

  private ApiResponse(boolean success, T data, ErrorBody error) {
    this.success = success;
    this.data = data;
    this.error = error;
  }

  public static <T> ApiResponse<T> ok(T data) {
    return new ApiResponse<T>(true, data, null);
  }

  public static <T> ApiResponse<T> ok() {
    return new ApiResponse<T>(true, null, null);
  }

  public static <T> ApiResponse<T> fail(ErrorCode code) {
    return fail(code, code.message());
  }

  public static <T> ApiResponse<T> fail(ErrorCode code, String message) {
    return new ApiResponse<T>(false, null, new ErrorBody(code.name(), message));
  }

  public boolean isSuccess() {
    return success;
  }

  public T getData() {
    return data;
  }

  public ErrorBody getError() {
    return error;
  }
}

package com.example.eduhub.common.error;

/**
 * 인증에 실패했을 때 던진다(NFR-03). GlobalExceptionHandler가 401로 바꾼다.
 *
 * <p>code는 ErrorResponse.code로 그대로 나간다(예: INVALID_CREDENTIALS, UNAUTHORIZED).
 */
public class UnauthorizedException extends RuntimeException {

  private final String code;

  public UnauthorizedException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String getCode() {
    return code;
  }
}

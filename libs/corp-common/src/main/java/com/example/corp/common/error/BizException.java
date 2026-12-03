package com.example.corp.common.error;

/**
 * 업무 규칙 위반을 나타내는 예외. 오류 코드가 HTTP 상태와 기본 메시지를 정한다.
 *
 * <p>예제와 다른 점: 대상 정보(id 등)를 메시지에 붙일 수 있도록 {@link #BizException(ErrorCode, String)}을 추가했다.
 */
public class BizException extends RuntimeException {

  private final ErrorCode code;

  public BizException(ErrorCode code) {
    super(code.message());
    this.code = code;
  }

  /** 기본 메시지 대신 상세 메시지를 쓴다. 코드와 상태는 그대로다. */
  public BizException(ErrorCode code, String message) {
    super(message);
    this.code = code;
  }

  public ErrorCode code() {
    return code;
  }
}

package com.example.corp.common.web;

import com.example.corp.common.api.ApiResponse;
import com.example.corp.common.error.BizException;
import com.example.corp.common.error.CommonErrorCode;
import com.example.corp.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 공통 예외 처리. 우선순위가 가장 낮아서, 앱이 같은 예외를 직접 처리하는 @RestControllerAdvice(@Order 높음)를 두면 앱 쪽이 먼저 적용된다. */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class CorpExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(CorpExceptionHandler.class);

  @ExceptionHandler(BizException.class)
  public ResponseEntity<ApiResponse<Void>> handleBiz(BizException e) {
    ErrorCode code = e.code();
    log.info("업무 오류: code={}, message={}", code.name(), e.getMessage());
    return ResponseEntity.status(code.status()).body(ApiResponse.<Void>fail(code, e.getMessage()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException e) {
    ErrorCode code = CommonErrorCode.COMMON_INVALID_INPUT;
    return ResponseEntity.status(code.status()).body(ApiResponse.<Void>fail(code));
  }
}

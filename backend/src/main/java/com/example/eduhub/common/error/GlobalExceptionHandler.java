package com.example.eduhub.common.error;

import java.util.List;
import java.util.stream.Collectors;
import javax.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 예외를 공통 ErrorResponse로 바꾼다. 도메인 패키지를 참조하지 않는다. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(NotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public ErrorResponse handleNotFound(NotFoundException e) {
    return new ErrorResponse("NOT_FOUND", e.getMessage());
  }

  @ExceptionHandler(ConflictException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public ErrorResponse handleConflict(ConflictException e) {
    return new ErrorResponse(e.getCode(), e.getMessage());
  }

  /** NFR-03: 로그인 실패, 토큰 사용자 없음. */
  @ExceptionHandler(UnauthorizedException.class)
  @ResponseStatus(HttpStatus.UNAUTHORIZED)
  public ErrorResponse handleUnauthorized(UnauthorizedException e) {
    return new ErrorResponse(e.getCode(), e.getMessage());
  }

  /** @Valid 요청 본문 검증 실패. 필드별 메시지를 함께 돌려준다. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ErrorResponse handleValidation(MethodArgumentNotValidException e) {
    List<FieldErrorResponse> fieldErrors =
        e.getBindingResult().getFieldErrors().stream()
            .map(error -> new FieldErrorResponse(error.getField(), error.getDefaultMessage()))
            .collect(Collectors.toList());
    return new ErrorResponse("VALIDATION_ERROR", "입력값을 확인해 주세요.", fieldErrors);
  }

  /** JSON 형식 오류, 날짜·숫자 변환 실패 등 본문을 읽을 수 없는 경우. */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ErrorResponse handleNotReadable(HttpMessageNotReadableException e) {
    return new ErrorResponse("INVALID_REQUEST", "요청 본문을 읽을 수 없습니다. 형식을 확인해 주세요.");
  }

  /** 경로 변수·쿼리 파라미터 타입 불일치(예: /courses/abc). */
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ErrorResponse handleTypeMismatch(MethodArgumentTypeMismatchException e) {
    return new ErrorResponse("INVALID_REQUEST", "잘못된 요청 값입니다: " + e.getName());
  }

  /** FR-04: 유니크 제약 등 DB 무결성 위반. SQL·제약 이름은 노출하지 않는다. */
  @ExceptionHandler(DataIntegrityViolationException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public ErrorResponse handleDataIntegrity(DataIntegrityViolationException e) {
    // 제약 이름만 남긴다. SQL·바인딩 값은 남기지 않는다.
    String name = ConstraintNames.of(e);
    log.warn("데이터 무결성 위반: constraint={}", name == null ? "unknown" : name);
    return new ErrorResponse("DATA_CONFLICT", "요청을 처리할 수 없습니다. 이미 처리되었거나 충돌한 요청입니다.");
  }

  /** 정합성 위반 등 서버 내부 오류. 메시지·스택은 응답에 노출하지 않고 로그에만 남긴다. */
  @ExceptionHandler(IllegalStateException.class)
  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  public ErrorResponse handleIllegalState(IllegalStateException e) {
    log.error("내부 상태 오류", e);
    return new ErrorResponse("INTERNAL_ERROR", "요청을 처리하지 못했습니다.");
  }

  /** FR-04: 필수 요청 헤더 누락. 헤더 이름만 알려 준다. */
  @ExceptionHandler(MissingRequestHeaderException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ErrorResponse handleMissingHeader(MissingRequestHeaderException e) {
    return new ErrorResponse("INVALID_REQUEST", "필수 헤더가 없습니다: " + e.getHeaderName());
  }

  /** FR-04: @Validated 컨트롤러의 파라미터 검증 실패(@Positive 등). */
  @ExceptionHandler(ConstraintViolationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ErrorResponse handleConstraintViolation(ConstraintViolationException e) {
    return new ErrorResponse("INVALID_REQUEST", "잘못된 요청 값입니다.");
  }
}

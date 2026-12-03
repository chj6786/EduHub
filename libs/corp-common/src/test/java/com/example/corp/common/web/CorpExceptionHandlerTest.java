package com.example.corp.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.corp.common.api.ApiResponse;
import com.example.corp.common.error.BizException;
import com.example.corp.common.error.CommonErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;

class CorpExceptionHandlerTest {

  private final CorpExceptionHandler handler = new CorpExceptionHandler();

  @Test
  void handleBiz_usesCodeStatusAndDefaultMessage() {
    ResponseEntity<ApiResponse<Void>> response =
        handler.handleBiz(new BizException(CommonErrorCode.COMMON_FORBIDDEN));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(response.getBody().isSuccess()).isFalse();
    assertThat(response.getBody().getError().code()).isEqualTo("COMMON_FORBIDDEN");
    assertThat(response.getBody().getError().message())
        .isEqualTo(CommonErrorCode.COMMON_FORBIDDEN.message());
  }

  @Test
  void handleBiz_withMessageOverload_keepsStatusAndUsesGivenMessage() {
    ResponseEntity<ApiResponse<Void>> response =
        handler.handleBiz(new BizException(CommonErrorCode.COMMON_UNAUTHORIZED, "id=7"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody().getError().code()).isEqualTo("COMMON_UNAUTHORIZED");
    assertThat(response.getBody().getError().message()).isEqualTo("id=7");
  }

  @Test
  void handleValidation_returnsInvalidInput400() throws Exception {
    MethodParameter parameter = new MethodParameter(String.class.getMethod("length"), -1);
    MethodArgumentNotValidException exception =
        new MethodArgumentNotValidException(
            parameter, new BeanPropertyBindingResult(new Object(), "target"));

    ResponseEntity<ApiResponse<Void>> response = handler.handleValidation(exception);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().getError().code()).isEqualTo("COMMON_INVALID_INPUT");
  }
}

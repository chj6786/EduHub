package com.example.eduhub.auth.api;

import com.example.eduhub.auth.CurrentUser;
import com.example.eduhub.auth.application.AuthService;
import com.example.eduhub.auth.application.LoginRequest;
import com.example.eduhub.auth.application.LoginResponse;
import com.example.eduhub.auth.application.UserResponse;
import com.example.eduhub.common.error.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import javax.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인과 현재 사용자 (NFR-03, D-10). */
@Tag(name = "Auth", description = "로그인과 현재 사용자")
@RestController
@RequestMapping("/api")
public class AuthController {

  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  @Operation(summary = "로그인 (사번·비밀번호로 JWT 발급)")
  @ApiResponse(responseCode = "200", description = "로그인 성공")
  @ApiResponse(
      responseCode = "400",
      description = "입력값 오류 (VALIDATION_ERROR)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "사번 또는 비밀번호가 올바르지 않음 (INVALID_CREDENTIALS)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping("/auth/login")
  public LoginResponse login(@Valid @RequestBody LoginRequest request) {
    return authService.login(request);
  }

  @Operation(summary = "현재 로그인한 사용자 조회")
  @ApiResponse(responseCode = "200", description = "현재 사용자")
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음 (UNAUTHORIZED)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @GetMapping("/me")
  public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
    return authService.me(CurrentUser.from(jwt).id());
  }
}

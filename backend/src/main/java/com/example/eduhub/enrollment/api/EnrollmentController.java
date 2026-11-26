package com.example.eduhub.enrollment.api;

import com.example.eduhub.auth.CurrentUser;
import com.example.eduhub.common.error.ErrorResponse;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import com.example.eduhub.enrollment.application.EnrollmentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수강 신청 (FR-04).
 *
 * <p>신청자 직원 ID는 요청 값이 아니라 토큰의 sub에서 꺼낸다(D-13, D-05).
 */
@Tag(name = "Enrollment", description = "수강 신청 (로그인 필요, 신청자는 토큰으로 식별)")
@RestController
@RequestMapping("/api/v1")
public class EnrollmentController {

  private final EnrollmentCommandService enrollmentCommandService;

  public EnrollmentController(EnrollmentCommandService enrollmentCommandService) {
    this.enrollmentCommandService = enrollmentCommandService;
  }

  @Operation(summary = "수강 신청 (정원이 차면 409 SESSION_FULL, 시작일 전날까지 신청 가능)")
  @ApiResponse(responseCode = "201", description = "신청 확정됨")
  @ApiResponse(
      responseCode = "400",
      description = "경로 변수 형식 오류 (INVALID_REQUEST)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음 (UNAUTHORIZED)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "404",
      description = "회차가 없음 (NOT_FOUND)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "409",
      description =
          "신청할 수 없음 (SESSION_CLOSED: 종료된 회차, SESSION_STARTED: 이미 시작된 회차, "
              + "ALREADY_ENROLLED: 이미 신청함, SESSION_FULL: 정원 초과)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping("/sessions/{sessionId}/enrollments")
  public ResponseEntity<EnrollmentResponse> enroll(
      @PathVariable Long sessionId, @AuthenticationPrincipal Jwt jwt) {
    Long employeeId = CurrentUser.from(jwt).id();
    EnrollmentResponse created = enrollmentCommandService.enroll(sessionId, employeeId);
    return ResponseEntity.created(URI.create("/api/v1/enrollments/" + created.getId()))
        .body(created);
  }
}

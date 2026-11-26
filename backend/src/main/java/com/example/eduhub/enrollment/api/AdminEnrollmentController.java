package com.example.eduhub.enrollment.api;

import com.example.eduhub.common.error.ErrorResponse;
import com.example.eduhub.enrollment.application.CompletionRequest;
import com.example.eduhub.enrollment.application.CompletionResult;
import com.example.eduhub.enrollment.application.RosterResponse;
import com.example.eduhub.enrollment.application.RosterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자의 회차 명단 조회와 수료 처리 (FR-08). ADMIN 전용이다(D-11). 권한 검사는 SecurityConfig가 /api/v1/admin/** 에 건다. */
@Tag(name = "Enrollment Admin", description = "회차 명단과 수료 처리 (ADMIN 전용, D-11)")
@RestController
@RequestMapping("/api/v1/admin/sessions/{sessionId}")
@ApiResponse(
    responseCode = "401",
    description = "토큰이 없거나 유효하지 않음 (UNAUTHORIZED)",
    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(
    responseCode = "403",
    description = "ADMIN 권한이 아님 (FORBIDDEN)",
    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(
    responseCode = "404",
    description = "회차가 없음 (NOT_FOUND)",
    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
public class AdminEnrollmentController {

  private final RosterService rosterService;

  public AdminEnrollmentController(RosterService rosterService) {
    this.rosterService = rosterService;
  }

  @Operation(summary = "회차 명단 조회 (확정·수료, 대기 순번 순. 취소 제외)")
  @ApiResponse(responseCode = "200", description = "조회됨")
  @ApiResponse(
      responseCode = "400",
      description = "경로 값 형식 오류 (INVALID_REQUEST)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @GetMapping("/roster")
  public RosterResponse roster(@PathVariable Long sessionId) {
    return rosterService.roster(sessionId);
  }

  @Operation(summary = "수료 처리 (되는 사람만 처리하고 안 되는 사람은 사유와 함께 반환, 종료된 회차도 가능)")
  @ApiResponse(responseCode = "200", description = "처리됨 (completed, failed)")
  @ApiResponse(
      responseCode = "400",
      description = "입력값 오류 (VALIDATION_ERROR, INVALID_REQUEST)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "409",
      description = "회차가 아직 시작하지 않음 (SESSION_NOT_STARTED)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping("/completions")
  public CompletionResult complete(
      @PathVariable Long sessionId, @Valid @RequestBody CompletionRequest request) {
    return rosterService.complete(sessionId, request);
  }
}

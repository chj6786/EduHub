package com.example.eduhub.enrollment.api;

import com.example.eduhub.auth.CurrentUser;
import com.example.eduhub.common.error.ErrorResponse;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import com.example.eduhub.enrollment.application.EnrollmentResponse;
import com.example.eduhub.enrollment.application.MyEnrollmentQueryService;
import com.example.eduhub.enrollment.application.MyEnrollmentResponse;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수강 신청·대기 등록, 본인 취소, 내 신청 내역 (FR-04, FR-05, FR-06, FR-07).
 *
 * <p>직원 ID는 요청 값이 아니라 토큰의 sub에서 꺼낸다(D-13, D-05).
 */
@Tag(name = "Enrollment", description = "수강 신청·취소와 내 신청 내역 (로그인 필요, 사원은 토큰으로 식별)")
@RestController
public class EnrollmentController {

  private final EnrollmentCommandService enrollmentCommandService;
  private final MyEnrollmentQueryService myEnrollmentQueryService;

  public EnrollmentController(
      EnrollmentCommandService enrollmentCommandService,
      MyEnrollmentQueryService myEnrollmentQueryService) {
    this.enrollmentCommandService = enrollmentCommandService;
    this.myEnrollmentQueryService = myEnrollmentQueryService;
  }

  @Operation(summary = "수강 신청 (정원이 차면 대기 등록, 시작일 전날까지 신청 가능)")
  @ApiResponse(
      responseCode = "201",
      description = "신청 확정(CONFIRMED). 자리가 없으면 대기(WAITING)로 등록되고 waitingNumber에 대기 순번이 담긴다")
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
              + "ALREADY_ENROLLED: 이미 신청(확정 또는 대기)함)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping("/api/v1/sessions/{sessionId}/enrollments")
  public ResponseEntity<EnrollmentResponse> enroll(
      @PathVariable Long sessionId, @AuthenticationPrincipal Jwt jwt) {
    Long employeeId = CurrentUser.from(jwt).id();
    EnrollmentResponse created = enrollmentCommandService.enroll(sessionId, employeeId);
    return ResponseEntity.created(URI.create("/api/v1/enrollments/" + created.getId()))
        .body(created);
  }

  @Operation(summary = "수강 신청 취소 (본인 신청만, 확정자가 취소하면 대기 1순위가 자동 확정)")
  @ApiResponse(responseCode = "200", description = "취소됨(CANCELLED)")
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
      description = "신청이 없거나 본인 신청이 아님 (NOT_FOUND)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "409",
      description =
          "취소할 수 없음 (NOT_CANCELLABLE: 이미 취소됐거나 수료한 신청, SESSION_CLOSED: 종료된 회차, "
              + "SESSION_STARTED: 이미 시작했거나 오늘 시작하는 회차)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping("/api/v1/enrollments/{enrollmentId}/cancel")
  public EnrollmentResponse cancel(
      @PathVariable Long enrollmentId, @AuthenticationPrincipal Jwt jwt) {
    return enrollmentCommandService.cancel(enrollmentId, CurrentUser.from(jwt).id());
  }

  /** FR-07, D-12, D-13: 내 신청 내역. 직원 ID는 토큰 sub에서 꺼낸다. */
  @Operation(summary = "내 신청 내역 (상태 필터 선택, 신청 최신순)")
  @ApiResponse(responseCode = "200", description = "내 신청 목록. 없으면 빈 배열")
  @ApiResponse(
      responseCode = "400",
      description = "status 값이 올바르지 않음 (INVALID_REQUEST)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "토큰이 없거나 유효하지 않음 (UNAUTHORIZED)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @GetMapping("/api/me/enrollments")
  public List<MyEnrollmentResponse> myEnrollments(
      @Parameter(description = "신청 상태 필터(CONFIRMED, WAITING, CANCELLED, COMPLETED). 생략하면 전체")
          @RequestParam(required = false)
          EnrollmentStatus status,
      @AuthenticationPrincipal Jwt jwt) {
    return myEnrollmentQueryService.find(CurrentUser.from(jwt).id(), status);
  }
}

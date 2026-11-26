package com.example.eduhub.enrollment.api;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.auth.config.SecurityConfig;
import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.common.error.NotFoundException;
import com.example.eduhub.common.error.SecurityErrorHandlers;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import com.example.eduhub.enrollment.application.EnrollmentResponse;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** 신청 API의 응답 코드, 경로 변수 검증(400), 서비스 예외 변환(404, 409) (FR-04). DB 없이 돈다. */
@WebMvcTest(EnrollmentController.class)
@Import({SecurityConfig.class, SecurityErrorHandlers.class})
class EnrollmentControllerTest {

  private static final String URL = "/api/v1/sessions/10/enrollments";

  @Autowired private MockMvc mockMvc;

  @MockBean private EnrollmentCommandService enrollmentCommandService;

  @MockBean private JwtDecoder jwtDecoder;

  private static RequestPostProcessor employee() {
    return jwt()
        .jwt(j -> j.subject("100").claim("role", "EMPLOYEE"))
        .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"));
  }

  /** NFR-03, D-11: 신청 API는 인증이 필요하다. */
  @Test
  void enroll_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(post(URL))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void enroll_returns201WithLocationAndBody() throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L))
        .willReturn(
            new EnrollmentResponse(
                55L, 10L, 100L, EnrollmentStatus.CONFIRMED, LocalDateTime.of(2026, 1, 2, 3, 4)));

    mockMvc
        .perform(post(URL).with(employee()))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/enrollments/55"))
        .andExpect(jsonPath("$.id").value(55))
        .andExpect(jsonPath("$.sessionId").value(10))
        .andExpect(jsonPath("$.employeeId").value(100))
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.waitingNumber").value(org.hamcrest.Matchers.nullValue()))
        .andExpect(jsonPath("$.createdAt").exists());
  }

  /** D-13: 신청자는 헤더가 아니라 토큰의 sub에서 꺼낸다. */
  @Test
  void enroll_usesTokenSubjectAsEmployeeId() throws Exception {
    given(enrollmentCommandService.enroll(10L, 7L))
        .willReturn(
            new EnrollmentResponse(
                56L, 10L, 7L, EnrollmentStatus.CONFIRMED, LocalDateTime.of(2026, 1, 2, 3, 4)));

    mockMvc
        .perform(
            post(URL)
                .with(
                    jwt()
                        .jwt(j -> j.subject("7").claim("role", "EMPLOYEE"))
                        .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.employeeId").value(7));

    verify(enrollmentCommandService).enroll(10L, 7L);
  }

  @Test
  void enroll_nonNumericSessionId_returns400() throws Exception {
    mockMvc
        .perform(post("/api/v1/sessions/abc/enrollments").with(employee()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void enroll_sessionNotFound_returns404() throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L))
        .willThrow(new NotFoundException("회차를 찾을 수 없습니다."));

    mockMvc
        .perform(post(URL).with(employee()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void enroll_sessionClosed_returns409() throws Exception {
    assertConflict("SESSION_CLOSED");
  }

  @Test
  void enroll_sessionStarted_returns409() throws Exception {
    assertConflict("SESSION_STARTED");
  }

  @Test
  void enroll_alreadyEnrolled_returns409() throws Exception {
    assertConflict("ALREADY_ENROLLED");
  }

  /** FR-05: 정원이 차서 대기로 등록되면 201과 함께 status=WAITING, waitingNumber를 돌려준다. */
  @Test
  void enroll_waiting_returns201WithWaitingNumber() throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L))
        .willReturn(
            new EnrollmentResponse(
                57L, 10L, 100L, EnrollmentStatus.WAITING, LocalDateTime.of(2026, 1, 2, 3, 4), 3));

    mockMvc
        .perform(post(URL).with(employee()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("WAITING"))
        .andExpect(jsonPath("$.waitingNumber").value(3));
  }

  private static final String CANCEL_URL = "/api/v1/enrollments/55/cancel";

  @Test
  void cancel_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(post(CANCEL_URL))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    verifyNoInteractions(enrollmentCommandService);
  }

  /** FR-06, D-13: 200과 CANCELLED 본문, 직원 ID는 토큰 sub에서 꺼낸다. */
  @Test
  void cancel_returns200WithBodyAndUsesTokenSubject() throws Exception {
    given(enrollmentCommandService.cancel(55L, 7L))
        .willReturn(
            new EnrollmentResponse(
                55L, 10L, 7L, EnrollmentStatus.CANCELLED, LocalDateTime.of(2026, 1, 2, 3, 4)));

    mockMvc
        .perform(
            post(CANCEL_URL)
                .with(
                    jwt()
                        .jwt(j -> j.subject("7").claim("role", "EMPLOYEE"))
                        .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(55))
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.waitingNumber").value(org.hamcrest.Matchers.nullValue()));

    verify(enrollmentCommandService).cancel(55L, 7L);
  }

  @Test
  void cancel_nonNumericEnrollmentId_returns400() throws Exception {
    mockMvc
        .perform(post("/api/v1/enrollments/abc/cancel").with(employee()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void cancel_notFound_returns404() throws Exception {
    given(enrollmentCommandService.cancel(55L, 100L))
        .willThrow(new NotFoundException("신청을 찾을 수 없습니다."));

    mockMvc
        .perform(post(CANCEL_URL).with(employee()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void cancel_conflicts_return409() throws Exception {
    for (String code : new String[] {"NOT_CANCELLABLE", "SESSION_CLOSED", "SESSION_STARTED"}) {
      org.mockito.Mockito.reset(enrollmentCommandService);
      given(enrollmentCommandService.cancel(55L, 100L))
          .willThrow(new ConflictException(code, "충돌"));

      mockMvc
          .perform(post(CANCEL_URL).with(employee()))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value(code));
    }
  }

  private void assertConflict(String code) throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L)).willThrow(new ConflictException(code, "충돌"));

    mockMvc
        .perform(post(URL).with(employee()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code));
  }
}

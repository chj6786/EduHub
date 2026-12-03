package com.example.eduhub.enrollment.api;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.corp.common.error.BizException;
import com.example.corp.common.error.ErrorCode;
import com.example.eduhub.auth.config.SecurityConfig;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.common.error.SecurityErrorHandlers;
import com.example.eduhub.course.domain.CourseErrorCode;
import com.example.eduhub.course.domain.CourseSessionStatus;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import com.example.eduhub.enrollment.application.EnrollmentResponse;
import com.example.eduhub.enrollment.application.MyEnrollmentQueryService;
import com.example.eduhub.enrollment.application.MyEnrollmentResponse;
import com.example.eduhub.enrollment.domain.EnrollmentErrorCode;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * 신청·취소·내 신청 내역 API의 응답 코드, 요청 값 검증(400), 서비스 예외 변환(404, 409), 토큰 사원 식별 (FR-04~FR-07). DB 없이 돈다.
 */
@WebMvcTest(EnrollmentController.class)
@Import({SecurityConfig.class, SecurityErrorHandlers.class})
class EnrollmentControllerTest {

  private static final String URL = "/api/v1/sessions/10/enrollments";

  @Autowired private MockMvc mockMvc;

  @MockBean private EnrollmentCommandService enrollmentCommandService;

  @MockBean private MyEnrollmentQueryService myEnrollmentQueryService;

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
        .willThrow(new BizException(GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다."));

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
        .willThrow(new BizException(GeneralErrorCode.NOT_FOUND, "신청을 찾을 수 없습니다."));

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
          .willThrow(new BizException(errorCode(code), "충돌"));

      mockMvc
          .perform(post(CANCEL_URL).with(employee()))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value(code));
    }
  }

  private static final String ME_URL = "/api/me/enrollments";

  private static RequestPostProcessor employee7() {
    return jwt()
        .jwt(j -> j.subject("7").claim("role", "EMPLOYEE"))
        .authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"));
  }

  /** FR-07, NFR-03: 내 신청 내역은 인증이 필요하다. */
  @Test
  void myEnrollments_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(get(ME_URL))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    verifyNoInteractions(myEnrollmentQueryService);
  }

  /** D-13: 직원 ID는 토큰 sub에서 꺼내고, status 생략 시 null로 넘긴다. */
  @Test
  void myEnrollments_usesTokenSubjectAndNullStatus() throws Exception {
    given(myEnrollmentQueryService.find(7L, null)).willReturn(Collections.emptyList());

    mockMvc
        .perform(get(ME_URL).with(employee7()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(0));

    verify(myEnrollmentQueryService).find(7L, null);
  }

  @Test
  void myEnrollments_statusParam_isPassedToService() throws Exception {
    given(myEnrollmentQueryService.find(7L, EnrollmentStatus.WAITING))
        .willReturn(Collections.emptyList());

    mockMvc
        .perform(get(ME_URL).param("status", "WAITING").with(employee7()))
        .andExpect(status().isOk());

    verify(myEnrollmentQueryService).find(7L, EnrollmentStatus.WAITING);
  }

  @Test
  void myEnrollments_invalidStatus_returns400() throws Exception {
    mockMvc
        .perform(get(ME_URL).param("status", "XYZ").with(employee7()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(myEnrollmentQueryService);
  }

  @Test
  void myEnrollments_returnsFields() throws Exception {
    given(myEnrollmentQueryService.find(7L, null))
        .willReturn(
            Arrays.asList(
                new MyEnrollmentResponse(
                    55L,
                    10L,
                    3L,
                    "Spring 입문",
                    LocalDate.of(2026, 12, 1),
                    "본사 3층",
                    CourseSessionStatus.OPEN,
                    EnrollmentStatus.WAITING,
                    2,
                    LocalDateTime.of(2026, 11, 20, 9, 30, 0)),
                new MyEnrollmentResponse(
                    56L,
                    11L,
                    4L,
                    "JPA",
                    LocalDate.of(2026, 12, 5),
                    "온라인",
                    CourseSessionStatus.CLOSED,
                    EnrollmentStatus.CONFIRMED,
                    null,
                    LocalDateTime.of(2026, 11, 19, 9, 30, 0))));

    mockMvc
        .perform(get(ME_URL).with(employee7()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].enrollmentId").value(55))
        .andExpect(jsonPath("$[0].sessionId").value(10))
        .andExpect(jsonPath("$[0].courseId").value(3))
        .andExpect(jsonPath("$[0].sessionStatus").value("OPEN"))
        .andExpect(jsonPath("$[0].courseTitle").value("Spring 입문"))
        .andExpect(jsonPath("$[0].sessionStartDate").value("2026-12-01"))
        .andExpect(jsonPath("$[0].sessionPlace").value("본사 3층"))
        .andExpect(jsonPath("$[0].status").value("WAITING"))
        .andExpect(jsonPath("$[0].waitingNumber").value(2))
        .andExpect(jsonPath("$[0].enrolledAt").value("2026-11-20T09:30:00"))
        .andExpect(jsonPath("$[1].courseId").value(4))
        .andExpect(jsonPath("$[1].sessionStatus").value("CLOSED"))
        .andExpect(jsonPath("$[1].status").value("CONFIRMED"))
        .andExpect(jsonPath("$[1].waitingNumber").value(org.hamcrest.Matchers.nullValue()));
  }

  private void assertConflict(String code) throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L))
        .willThrow(new BizException(errorCode(code), "충돌"));

    mockMvc
        .perform(post(URL).with(employee()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code));
  }

  private static ErrorCode errorCode(String name) {
    for (ErrorCode code : EnrollmentErrorCode.values()) {
      if (code.name().equals(name)) {
        return code;
      }
    }
    return CourseErrorCode.valueOf(name);
  }
}

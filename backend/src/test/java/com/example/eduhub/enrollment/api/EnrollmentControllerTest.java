package com.example.eduhub.enrollment.api;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.common.error.NotFoundException;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import com.example.eduhub.enrollment.application.EnrollmentResponse;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

/** 신청 API의 응답 코드, 헤더 검증(400), 서비스 예외 변환(404, 409) (FR-04). DB 없이 돈다. */
@WebMvcTest(EnrollmentController.class)
class EnrollmentControllerTest {

  private static final String URL = "/api/v1/sessions/10/enrollments";

  @Autowired private MockMvc mockMvc;

  @MockBean private EnrollmentCommandService enrollmentCommandService;

  @Test
  void enroll_returns201WithLocationAndBody() throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L))
        .willReturn(
            new EnrollmentResponse(
                55L, 10L, 100L, EnrollmentStatus.CONFIRMED, LocalDateTime.of(2026, 1, 2, 3, 4)));

    mockMvc
        .perform(post(URL).header("X-Employee-Id", "100"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/enrollments/55"))
        .andExpect(jsonPath("$.id").value(55))
        .andExpect(jsonPath("$.sessionId").value(10))
        .andExpect(jsonPath("$.employeeId").value(100))
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.createdAt").exists());
  }

  @Test
  void enroll_missingHeader_returns400() throws Exception {
    mockMvc
        .perform(post(URL))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void enroll_zeroHeader_returns400() throws Exception {
    mockMvc
        .perform(post(URL).header("X-Employee-Id", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void enroll_nonNumericHeader_returns400() throws Exception {
    mockMvc
        .perform(post(URL).header("X-Employee-Id", "abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void enroll_nonNumericSessionId_returns400() throws Exception {
    mockMvc
        .perform(post("/api/v1/sessions/abc/enrollments").header("X-Employee-Id", "100"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(enrollmentCommandService);
  }

  @Test
  void enroll_sessionNotFound_returns404() throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L))
        .willThrow(new NotFoundException("회차를 찾을 수 없습니다."));

    mockMvc
        .perform(post(URL).header("X-Employee-Id", "100"))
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

  @Test
  void enroll_sessionFull_returns409() throws Exception {
    assertConflict("SESSION_FULL");
  }

  private void assertConflict(String code) throws Exception {
    given(enrollmentCommandService.enroll(10L, 100L)).willThrow(new ConflictException(code, "충돌"));

    mockMvc
        .perform(post(URL).header("X-Employee-Id", "100"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code));
  }
}

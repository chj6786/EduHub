package com.example.eduhub.enrollment.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.auth.config.SecurityConfig;
import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.common.error.NotFoundException;
import com.example.eduhub.common.error.SecurityErrorHandlers;
import com.example.eduhub.course.domain.CourseSessionStatus;
import com.example.eduhub.enrollment.application.CompletionRequest;
import com.example.eduhub.enrollment.application.CompletionResult;
import com.example.eduhub.enrollment.application.RosterEntry;
import com.example.eduhub.enrollment.application.RosterResponse;
import com.example.eduhub.enrollment.application.RosterService;
import com.example.eduhub.enrollment.domain.CompletionFailure;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** 명단·수료 API의 권한(401/403), 요청 검증(400), 서비스 예외 변환(404/409) (FR-08). DB 없이 돈다. */
@WebMvcTest(AdminEnrollmentController.class)
@Import({SecurityConfig.class, SecurityErrorHandlers.class})
class AdminEnrollmentControllerTest {

  private static final String ROSTER = "/api/v1/admin/sessions/5/roster";
  private static final String COMPLETIONS = "/api/v1/admin/sessions/5/completions";

  @Autowired private MockMvc mockMvc;

  @MockBean private RosterService rosterService;

  @MockBean private JwtDecoder jwtDecoder;

  private static RequestPostProcessor admin() {
    return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private org.springframework.test.web.servlet.ResultActions postCompletions(String body)
      throws Exception {
    return mockMvc.perform(
        post(COMPLETIONS).with(admin()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  @Test
  void roster_asAdmin_returns200WithBody() throws Exception {
    LocalDateTime at = LocalDateTime.of(2026, 1, 1, 9, 0);
    RosterResponse response =
        new RosterResponse(
            5L,
            "JPA 기초",
            LocalDate.of(2026, 6, 10),
            "강의실 A",
            2,
            1,
            CourseSessionStatus.OPEN,
            Arrays.asList(
                new RosterEntry(1L, 10L, "E100", "김하나", EnrollmentStatus.CONFIRMED, null, at)),
            Arrays.asList(new RosterEntry(2L, 11L, null, null, EnrollmentStatus.WAITING, 1, at)));
    given(rosterService.roster(5L)).willReturn(response);

    mockMvc
        .perform(get(ROSTER).with(admin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sessionId").value(5))
        .andExpect(jsonPath("$.courseTitle").value("JPA 기초"))
        .andExpect(jsonPath("$.confirmed[0].employeeNo").value("E100"))
        .andExpect(jsonPath("$.confirmed[0].status").value("CONFIRMED"))
        .andExpect(jsonPath("$.waiting[0].waitingNumber").value(1))
        .andExpect(jsonPath("$.waiting[0].name").isEmpty());
  }

  @Test
  void roster_unknownSession_returns404() throws Exception {
    given(rosterService.roster(5L)).willThrow(new NotFoundException("회차를 찾을 수 없습니다."));

    mockMvc
        .perform(get(ROSTER).with(admin()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void roster_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(get(ROSTER))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    verifyNoInteractions(rosterService);
  }

  @Test
  void roster_asEmployee_returns403() throws Exception {
    mockMvc
        .perform(get(ROSTER).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_asAdmin_returns200WithResult() throws Exception {
    given(rosterService.complete(eq(5L), any(CompletionRequest.class)))
        .willReturn(
            new CompletionResult(
                Arrays.asList(1L, 2L),
                Collections.singletonList(
                    new CompletionResult.Failure(3L, CompletionFailure.WAITING))));

    postCompletions("{\"employeeIds\":[1,2,3]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.completed[0]").value(1))
        .andExpect(jsonPath("$.completed[1]").value(2))
        .andExpect(jsonPath("$.failed[0].employeeId").value(3))
        .andExpect(jsonPath("$.failed[0].reason").value("WAITING"));
  }

  @Test
  void complete_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(
            post(COMPLETIONS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeIds\":[1]}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_asEmployee_returns403() throws Exception {
    mockMvc
        .perform(
            post(COMPLETIONS)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeIds\":[1]}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_emptyList_returns400() throws Exception {
    postCompletions("{\"employeeIds\":[]}").andExpect(status().isBadRequest());

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_missingList_returns400() throws Exception {
    postCompletions("{}").andExpect(status().isBadRequest());

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_201Ids_returns400() throws Exception {
    List<String> ids = new ArrayList<String>();
    for (int i = 1; i <= 201; i++) {
      ids.add(String.valueOf(i));
    }

    postCompletions("{\"employeeIds\":[" + String.join(",", ids) + "]}")
        .andExpect(status().isBadRequest());

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_200Ids_isAccepted() throws Exception {
    given(rosterService.complete(eq(5L), any(CompletionRequest.class)))
        .willReturn(
            new CompletionResult(
                Collections.<Long>emptyList(), Collections.<CompletionResult.Failure>emptyList()));
    List<String> ids = new ArrayList<String>();
    for (int i = 1; i <= 200; i++) {
      ids.add(String.valueOf(i));
    }

    postCompletions("{\"employeeIds\":[" + String.join(",", ids) + "]}").andExpect(status().isOk());
  }

  @Test
  void complete_negativeId_returns400() throws Exception {
    postCompletions("{\"employeeIds\":[1,-2]}").andExpect(status().isBadRequest());

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_nullElement_returns400() throws Exception {
    postCompletions("{\"employeeIds\":[1,null]}").andExpect(status().isBadRequest());

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_unknownSession_returns404() throws Exception {
    given(rosterService.complete(eq(5L), any(CompletionRequest.class)))
        .willThrow(new NotFoundException("회차를 찾을 수 없습니다."));

    postCompletions("{\"employeeIds\":[1]}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void complete_notStarted_returns409() throws Exception {
    given(rosterService.complete(eq(5L), any(CompletionRequest.class)))
        .willThrow(new ConflictException("SESSION_NOT_STARTED", "아직 시작하지 않았습니다."));

    postCompletions("{\"employeeIds\":[1]}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SESSION_NOT_STARTED"));
  }

  @Test
  void roster_nonNumericSessionId_returns400() throws Exception {
    mockMvc
        .perform(get("/api/v1/admin/sessions/abc/roster").with(admin()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(rosterService);
  }

  @Test
  void complete_nonNumericSessionId_returns400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/sessions/abc/completions")
                .with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeIds\":[1]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    verifyNoInteractions(rosterService);
  }
}

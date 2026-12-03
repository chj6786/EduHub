package com.example.eduhub.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.corp.common.auth.CurrentUser;
import com.example.corp.common.error.BizException;
import com.example.eduhub.auth.config.SecurityConfig;
import com.example.eduhub.course.domain.CourseErrorCode;
import javax.validation.constraints.Positive;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(GlobalExceptionHandlerTest.TestController.class)
@Import({
  GlobalExceptionHandlerTest.TestController.class,
  SecurityConfig.class,
  SecurityErrorHandlers.class
})
class GlobalExceptionHandlerTest {

  @Autowired private MockMvc mockMvc;

  @MockBean private JwtDecoder jwtDecoder;

  @Test
  void dataIntegrityViolation_returns409WithoutInternalDetail() throws Exception {
    mockMvc
        .perform(
            get("/test/conflict")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DATA_CONFLICT"))
        .andExpect(content().string(not(containsString("uk_enrollment"))))
        .andExpect(content().string(not(containsString("insert into"))));
  }

  @Test
  void missingHeader_returns400WithHeaderName() throws Exception {
    mockMvc
        .perform(
            get("/test/header")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value(containsString("X-Employee-Id")));
  }

  @Test
  void constraintViolation_returns400() throws Exception {
    mockMvc
        .perform(
            get("/test/positive")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE")))
                .param("n", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  void illegalState_returns500WithoutInternalDetail() throws Exception {
    mockMvc
        .perform(
            get("/test/illegal-state")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("secret-detail"))));
  }

  /** OPS-07: EduHub 핸들러가 corp-common 핸들러보다 먼저 적용되어 기존 ErrorResponse 형식(success 필드 없음)이 유지된다. */
  @Test
  void bizException_usesEduHubErrorResponseAndEnumStatus() throws Exception {
    mockMvc
        .perform(
            get("/test/biz").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("COURSE_CLOSED"))
        .andExpect(jsonPath("$.message").value("종료된 과정입니다. id=1"))
        .andExpect(jsonPath("$.success").doesNotExist());
  }

  @Test
  void bizException_internalError_hidesDetail() throws Exception {
    mockMvc
        .perform(
            get("/test/biz-internal")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("secret-detail"))));
  }

  /** OPS-07: corp-common 리졸버가 토큰의 sub·role에서 CurrentUser를 만든다. */
  @Test
  void currentUserParameter_isResolvedFromJwt() throws Exception {
    mockMvc
        .perform(
            get("/test/me")
                .with(
                    jwt()
                        .jwt(token -> token.subject("7").claim("role", "ADMIN"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk())
        .andExpect(content().string("7:true"));
  }

  /** OPS-07: 형식이 틀린 토큰은 기존과 같은 401 UNAUTHORIZED ErrorResponse다. */
  @Test
  void currentUserParameter_nonNumericSubject_returns401Unauthorized() throws Exception {
    mockMvc
        .perform(
            get("/test/me")
                .with(jwt().jwt(token -> token.subject("abc").claim("role", "EMPLOYEE"))))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.success").doesNotExist());
  }

  @Test
  void currentUserParameter_missingRole_returns401Unauthorized() throws Exception {
    mockMvc
        .perform(get("/test/me").with(jwt().jwt(token -> token.subject("7"))))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.success").doesNotExist());
  }

  @RestController
  @Validated
  static class TestController {

    @GetMapping("/test/illegal-state")
    public String illegalState() {
      throw new IllegalStateException("secret-detail");
    }

    @GetMapping("/test/biz")
    public String biz() {
      throw new BizException(CourseErrorCode.COURSE_CLOSED, "종료된 과정입니다. id=1");
    }

    @GetMapping("/test/biz-internal")
    public String bizInternal() {
      throw new BizException(GeneralErrorCode.INTERNAL_ERROR, "secret-detail");
    }

    @GetMapping("/test/me")
    public String me(CurrentUser user) {
      return user.employeeId() + ":" + user.isAdmin();
    }

    @GetMapping("/test/conflict")
    public String conflict() {
      throw new DataIntegrityViolationException(
          "could not execute statement; SQL [insert into enrollment]; constraint [uk_enrollment]");
    }

    @GetMapping("/test/header")
    public String header(@RequestHeader("X-Employee-Id") Long id) {
      return "ok";
    }

    @GetMapping("/test/positive")
    public String positive(@RequestParam("n") @Positive int n) {
      return "ok";
    }
  }
}

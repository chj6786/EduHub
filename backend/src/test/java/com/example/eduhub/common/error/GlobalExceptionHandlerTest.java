package com.example.eduhub.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import javax.validation.constraints.Positive;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(GlobalExceptionHandlerTest.TestController.class)
@Import(GlobalExceptionHandlerTest.TestController.class)
class GlobalExceptionHandlerTest {

  @Autowired private MockMvc mockMvc;

  @Test
  void dataIntegrityViolation_returns409WithoutInternalDetail() throws Exception {
    mockMvc
        .perform(get("/test/conflict"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DATA_CONFLICT"))
        .andExpect(content().string(not(containsString("uk_enrollment"))))
        .andExpect(content().string(not(containsString("insert into"))));
  }

  @Test
  void missingHeader_returns400WithHeaderName() throws Exception {
    mockMvc
        .perform(get("/test/header"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value(containsString("X-Employee-Id")));
  }

  @Test
  void constraintViolation_returns400() throws Exception {
    mockMvc
        .perform(get("/test/positive").param("n", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @RestController
  @Validated
  static class TestController {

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

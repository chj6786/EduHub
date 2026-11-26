package com.example.eduhub.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** NFR-04: 생성 클라이언트용 스펙에 인증 주체(jwt)가 노출되지 않고, 공개 API만 bearer 요구가 빠진다. */
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDocsTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;

  private JsonNode docs;

  @BeforeEach
  void loadDocs() throws Exception {
    String body =
        mockMvc
            .perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    docs = objectMapper.readTree(body);
  }

  @Test
  void authenticationPrincipal_isNotExposedAsParameter() {
    assertNoJwtParam(docs.at("/paths/~1api~1me/get"));
    assertNoJwtParam(docs.at("/paths/~1api~1v1~1sessions~1{sessionId}~1enrollments/post"));
    assertThat(docs.at("/components/schemas/Jwt").isMissingNode()).isTrue();
  }

  @Test
  void protectedOperations_keepBearerRequirement() {
    assertBearerApplied(docs.at("/paths/~1api~1me/get"));
    assertBearerApplied(docs.at("/paths/~1api~1v1~1sessions~1{sessionId}~1enrollments/post"));
  }

  @Test
  void publicOperations_haveEmptySecurity() {
    assertEmptySecurity(docs.at("/paths/~1api~1auth~1login/post"));
    assertEmptySecurity(docs.at("/paths/~1api~1health/get"));
    assertEmptySecurity(docs.at("/paths/~1api~1v1~1courses/get"));
  }

  @Test
  void bearerScheme_isHttpBearer() {
    JsonNode scheme = docs.at("/components/securitySchemes/bearerAuth");
    assertThat(scheme.path("type").asText()).isEqualTo("http");
    assertThat(scheme.path("scheme").asText()).isEqualTo("bearer");
  }

  private void assertNoJwtParam(JsonNode operation) {
    assertThat(operation.isMissingNode()).isFalse();
    for (JsonNode p : operation.path("parameters")) {
      assertThat(p.path("name").asText()).isNotEqualTo("jwt");
    }
  }

  private void assertBearerApplied(JsonNode operation) {
    assertThat(operation.isMissingNode()).isFalse();
    JsonNode security = operation.path("security");
    // security가 없으면 전역 bearerAuth가 적용된다. 있다면 빈 리스트가 아니어야 한다.
    if (!security.isMissingNode()) {
      assertThat(security.size()).isGreaterThan(0);
      assertThat(security.get(0).has("bearerAuth")).isTrue();
    } else {
      assertThat(docs.at("/security/0").has("bearerAuth")).isTrue();
    }
  }

  private void assertEmptySecurity(JsonNode operation) {
    assertThat(operation.isMissingNode()).isFalse();
    assertThat(operation.path("security").isArray()).isTrue();
    assertThat(operation.path("security").size()).isZero();
  }
}

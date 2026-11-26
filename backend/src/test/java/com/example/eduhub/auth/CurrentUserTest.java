package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.auth.domain.EmployeeRole;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** NFR-03, D-13: 토큰 클레임에서 현재 사용자를 꺼내는 규칙. */
class CurrentUserTest {

  @Test
  void from_validToken_returnsIdAndRole() {
    CurrentUser user = CurrentUser.from(jwt("7", "ADMIN"));

    assertThat(user.id()).isEqualTo(7L);
    assertThat(user.role()).isEqualTo(EmployeeRole.ADMIN);
  }

  @Test
  void from_nonNumericSubject_throwsInvalidBearerToken() {
    assertThatThrownBy(() -> CurrentUser.from(jwt("abc", "EMPLOYEE")))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  @Test
  void from_missingRole_throwsInvalidBearerToken() {
    assertThatThrownBy(() -> CurrentUser.from(jwt("7", null)))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  @Test
  void from_unknownRole_throwsInvalidBearerToken() {
    assertThatThrownBy(() -> CurrentUser.from(jwt("7", "SUPERUSER")))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  private Jwt jwt(String subject, String role) {
    Jwt.Builder builder =
        Jwt.withTokenValue("token")
            .header("alg", "HS256")
            .subject(subject)
            .issuedAt(Instant.parse("2026-01-01T00:00:00Z"))
            .expiresAt(Instant.parse("2026-01-01T01:00:00Z"));
    if (role != null) {
      builder.claim("role", role);
    }
    return builder.build();
  }
}

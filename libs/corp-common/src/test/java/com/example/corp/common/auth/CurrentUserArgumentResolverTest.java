package com.example.corp.common.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.corp.common.error.BizException;
import com.example.corp.common.error.CommonErrorCode;
import java.time.Instant;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CurrentUserArgumentResolverTest {

  private final CurrentUserArgumentResolver resolver = new CurrentUserArgumentResolver();

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void resolveArgument_withJwtPrincipal_buildsCurrentUser() {
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(jwt("7", "ADMIN"), Collections.emptyList()));

    CurrentUser user = (CurrentUser) resolver.resolveArgument(null, null, null, null);

    assertThat(user.employeeId()).isEqualTo(7L);
    assertThat(user.name()).isEqualTo("홍길동");
    assertThat(user.isAdmin()).isTrue();
  }

  @Test
  void resolveArgument_withoutAuthentication_throwsCommonUnauthorized() {
    assertThatThrownBy(() -> resolver.resolveArgument(null, null, null, null))
        .isInstanceOfSatisfying(
            BizException.class,
            e -> assertThat(e.code()).isEqualTo(CommonErrorCode.COMMON_UNAUTHORIZED));
  }

  @Test
  void from_nonNumericSubject_throwsCommonUnauthorized() {
    assertThatThrownBy(() -> CurrentUser.from(jwt("abc", "EMPLOYEE")))
        .isInstanceOfSatisfying(
            BizException.class,
            e -> assertThat(e.code()).isEqualTo(CommonErrorCode.COMMON_UNAUTHORIZED));
  }

  @Test
  void from_missingRole_throwsCommonUnauthorized() {
    Jwt noRole =
        Jwt.withTokenValue("token")
            .header("alg", "HS256")
            .subject("7")
            .issuedAt(Instant.parse("2026-01-01T00:00:00Z"))
            .expiresAt(Instant.parse("2026-01-01T01:00:00Z"))
            .build();

    assertThatThrownBy(() -> CurrentUser.from(noRole))
        .isInstanceOfSatisfying(
            BizException.class,
            e -> assertThat(e.code()).isEqualTo(CommonErrorCode.COMMON_UNAUTHORIZED));
  }

  private Jwt jwt(String subject, String role) {
    return Jwt.withTokenValue("token")
        .header("alg", "HS256")
        .subject(subject)
        .claim("role", role)
        .claim("name", "홍길동")
        .issuedAt(Instant.parse("2026-01-01T00:00:00Z"))
        .expiresAt(Instant.parse("2026-01-01T01:00:00Z"))
        .build();
  }
}

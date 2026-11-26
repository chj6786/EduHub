package com.example.eduhub.auth;

import com.example.eduhub.auth.domain.EmployeeRole;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** NFR-03, D-13: 토큰에서 꺼낸 현재 사용자. 사용자 식별은 이 클래스 하나로만 한다. 형식이 틀린 토큰은 401이다. */
public final class CurrentUser {

  private final Long id;
  private final EmployeeRole role;

  private CurrentUser(Long id, EmployeeRole role) {
    this.id = id;
    this.role = role;
  }

  public static CurrentUser from(Jwt jwt) {
    String subject = jwt.getSubject();
    String roleClaim = jwt.getClaimAsString("role");
    if (subject == null || roleClaim == null) {
      throw invalid();
    }
    try {
      return new CurrentUser(Long.valueOf(subject), EmployeeRole.valueOf(roleClaim));
    } catch (IllegalArgumentException e) {
      throw invalid();
    }
  }

  private static OAuth2AuthenticationException invalid() {
    return new InvalidBearerTokenException("유효하지 않은 토큰입니다.");
  }

  public Long id() {
    return id;
  }

  public EmployeeRole role() {
    return role;
  }
}

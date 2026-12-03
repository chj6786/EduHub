package com.example.corp.common.auth;

import com.example.corp.common.error.BizException;
import com.example.corp.common.error.CommonErrorCode;
import org.springframework.security.oauth2.jwt.Jwt;

/** 토큰에서 꺼낸 현재 사용자. 클레임: sub(직원 id, 숫자), name(선택), role. 형식이 틀리면 COMMON_UNAUTHORIZED(401)를 던진다. */
public final class CurrentUser {

  private static final String ADMIN = "ADMIN";

  private final Long employeeId;
  private final String name;
  private final String role;

  public CurrentUser(Long employeeId, String name, String role) {
    this.employeeId = employeeId;
    this.name = name;
    this.role = role;
  }

  public static CurrentUser from(Jwt jwt) {
    String subject = jwt.getSubject();
    String role = jwt.getClaimAsString("role");
    if (subject == null || role == null) {
      throw new BizException(CommonErrorCode.COMMON_UNAUTHORIZED);
    }
    try {
      return new CurrentUser(Long.valueOf(subject), jwt.getClaimAsString("name"), role);
    } catch (NumberFormatException e) {
      throw new BizException(CommonErrorCode.COMMON_UNAUTHORIZED);
    }
  }

  public Long employeeId() {
    return employeeId;
  }

  public String name() {
    return name;
  }

  public String role() {
    return role;
  }

  public boolean isAdmin() {
    return ADMIN.equals(role);
  }
}

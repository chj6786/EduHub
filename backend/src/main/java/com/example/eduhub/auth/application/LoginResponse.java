package com.example.eduhub.auth.application;

/** 로그인 응답 DTO (NFR-03, D-10). expiresIn은 초 단위다. */
public class LoginResponse {

  private final String accessToken;
  private final String tokenType;
  private final long expiresIn;
  private final UserResponse user;

  public LoginResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
    this.accessToken = accessToken;
    this.tokenType = tokenType;
    this.expiresIn = expiresIn;
    this.user = user;
  }

  public String getAccessToken() {
    return accessToken;
  }

  public String getTokenType() {
    return tokenType;
  }

  public long getExpiresIn() {
    return expiresIn;
  }

  public UserResponse getUser() {
    return user;
  }
}

package com.example.eduhub.auth.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import javax.validation.constraints.AssertTrue;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConstructorBinding;
import org.springframework.validation.annotation.Validated;

/** NFR-03, D-10: JWT 설정. secret은 환경 변수로만 받고, HS256에 필요한 32바이트 미만이면 기동을 실패시킨다. */
@Validated
@ConstructorBinding
@ConfigurationProperties("eduhub.jwt")
public class JwtProperties {

  private static final int MIN_SECRET_BYTES = 32;

  @NotBlank private final String secret;

  @NotNull private final Duration expiresIn;

  public JwtProperties(String secret, Duration expiresIn) {
    this.secret = secret;
    this.expiresIn = expiresIn;
  }

  @AssertTrue(message = "eduhub.jwt.secret은 UTF-8 기준 32바이트 이상이어야 합니다.")
  public boolean isSecretLongEnough() {
    return secret == null || secret.getBytes(StandardCharsets.UTF_8).length >= MIN_SECRET_BYTES;
  }

  public Duration getExpiresIn() {
    return expiresIn;
  }

  public SecretKey secretKey() {
    return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
  }
}

package com.example.eduhub.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.auth.config.JwtConfig;
import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRepository;
import com.example.eduhub.auth.domain.EmployeeRole;
import com.example.eduhub.common.error.UnauthorizedException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.transaction.annotation.Transactional;

/** NFR-03, D-10, D-12: 로그인 발급·검증과 실패 응답 동일성. 비밀키는 환경 변수(.env)의 eduhub.jwt.secret을 쓴다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AuthService.class, JwtConfig.class, AuthServiceTest.FixedClockConfig.class})
class AuthServiceTest {

  /** JwtDecoder는 시스템 시계로 만료를 검사하므로 고정 시각을 먼 미래로 둔다. */
  private static final Instant NOW = Instant.parse("2099-01-15T00:00:00Z");

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    Clock clock() {
      return Clock.fixed(NOW, ZoneOffset.UTC);
    }
  }

  @Autowired private AuthService authService;
  @Autowired private EmployeeRepository employeeRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtDecoder jwtDecoder;

  private String randomPassword() {
    return UUID.randomUUID().toString();
  }

  private Employee save(String employeeNo, String password, EmployeeRole role) {
    return employeeRepository.saveAndFlush(
        new Employee(employeeNo, "테스터", passwordEncoder.encode(password), role));
  }

  @Test
  void login_success_issuesVerifiableToken() {
    String password = randomPassword();
    Employee employee = save("A-0001", password, EmployeeRole.ADMIN);

    LoginResponse response = authService.login(new LoginRequest("A-0001", password));

    Jwt jwt = jwtDecoder.decode(response.getAccessToken());
    assertThat(jwt.getSubject()).isEqualTo(String.valueOf(employee.getId()));
    assertThat(jwt.getClaimAsString("role")).isEqualTo("ADMIN");
    assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
    assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plusSeconds(60 * 60));
    assertThat(response.getTokenType()).isEqualTo("Bearer");
    assertThat(response.getExpiresIn()).isEqualTo(3600L);
    assertThat(response.getUser().getId()).isEqualTo(employee.getId());
    assertThat(response.getUser().getEmployeeNo()).isEqualTo("A-0001");
    assertThat(response.getUser().getName()).isEqualTo("테스터");
    assertThat(response.getUser().getRole()).isEqualTo(EmployeeRole.ADMIN);
  }

  @Test
  void login_unknownEmployeeNo_and_wrongPassword_failIdentically() {
    save("A-0002", randomPassword(), EmployeeRole.EMPLOYEE);

    Throwable unknown = catchLoginFailure(new LoginRequest("A-9999", randomPassword()));
    Throwable wrong = catchLoginFailure(new LoginRequest("A-0002", randomPassword()));

    assertThat(unknown).isInstanceOf(UnauthorizedException.class);
    assertThat(wrong).isInstanceOf(UnauthorizedException.class);
    assertThat(((UnauthorizedException) unknown).getCode()).isEqualTo("INVALID_CREDENTIALS");
    assertThat(((UnauthorizedException) wrong).getCode()).isEqualTo("INVALID_CREDENTIALS");
    assertThat(unknown.getMessage()).isEqualTo(wrong.getMessage());
  }

  private Throwable catchLoginFailure(LoginRequest request) {
    try {
      authService.login(request);
    } catch (RuntimeException e) {
      return e;
    }
    throw new AssertionError("로그인이 실패해야 한다");
  }

  /**
   * NFR-01, 최종 리뷰 W1: @DataJpaTest는 테스트 전체를 트랜잭션으로 감싸 런타임 확인이 안 되므로, login이 트랜잭션 없이 실행되도록 선언돼 있는지
   * 리플렉션으로 확인한다.
   */
  @Test
  void login_isNotTransactional_soBcryptDoesNotHoldConnection() throws Exception {
    assertThat(AnnotatedElementUtils.findMergedAnnotation(AuthService.class, Transactional.class))
        .isNull();
    assertThat(
            AnnotatedElementUtils.findMergedAnnotation(
                AuthService.class.getMethod("login", LoginRequest.class), Transactional.class))
        .isNull();
    Transactional me =
        AnnotatedElementUtils.findMergedAnnotation(
            AuthService.class.getMethod("me", Long.class), Transactional.class);
    assertThat(me).isNotNull();
    assertThat(me.readOnly()).isTrue();
  }

  @Test
  void me_existing_returnsUser() {
    Employee employee = save("A-0003", randomPassword(), EmployeeRole.EMPLOYEE);

    UserResponse user = authService.me(employee.getId());

    assertThat(user.getId()).isEqualTo(employee.getId());
    assertThat(user.getEmployeeNo()).isEqualTo("A-0003");
    assertThat(user.getRole()).isEqualTo(EmployeeRole.EMPLOYEE);
  }

  @Test
  void me_missing_throwsUnauthorized() {
    assertThatThrownBy(() -> authService.me(Long.MAX_VALUE))
        .isInstanceOf(UnauthorizedException.class)
        .extracting(e -> ((UnauthorizedException) e).getCode())
        .isEqualTo("UNAUTHORIZED");
  }
}

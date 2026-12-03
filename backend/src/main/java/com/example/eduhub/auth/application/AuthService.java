package com.example.eduhub.auth.application;

import com.example.corp.common.error.BizException;
import com.example.eduhub.auth.config.JwtProperties;
import com.example.eduhub.auth.domain.AuthErrorCode;
import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NFR-03, D-10, D-12: 로그인과 현재 사용자 조회. 토큰은 HS256 JWT(sub, role, iat, exp)로 발급한다. */
@Service
public class AuthService {

  private static final String TOKEN_TYPE = "Bearer";

  /** D-12: 사번이 있든 없든 같은 응답이어야 하므로 두 경우 모두 같은 메시지를 쓴다. */
  private static final String INVALID_CREDENTIALS_MESSAGE = "사번 또는 비밀번호가 올바르지 않습니다.";

  private final EmployeeRepository employeeRepository;
  private final PasswordEncoder passwordEncoder;
  private final JwtEncoder jwtEncoder;
  private final JwtProperties jwtProperties;
  private final Clock clock;

  /** D-12: 사번이 없을 때도 BCrypt 비교를 한 번 실행해 응답 시간 차이로 사번 존재를 추측하지 못하게 한다. */
  private final String dummyHash;

  public AuthService(
      EmployeeRepository employeeRepository,
      PasswordEncoder passwordEncoder,
      JwtEncoder jwtEncoder,
      JwtProperties jwtProperties,
      Clock clock) {
    this.employeeRepository = employeeRepository;
    this.passwordEncoder = passwordEncoder;
    this.jwtEncoder = jwtEncoder;
    this.jwtProperties = jwtProperties;
    this.clock = clock;
    this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
  }

  /**
   * NFR-01, 최종 리뷰 W1: 클래스 수준 @Transactional을 두지 않는다. 트랜잭션(=DB 커넥션) 안에서 BCrypt를 돌면 대량 로그인 요청이 커넥션 풀을
   * 고갈시켜 신청 경로를 막을 수 있다. 사원 조회는 리포지토리의 짧은 기본 트랜잭션으로 끝난다.
   */
  public LoginResponse login(LoginRequest request) {
    Optional<Employee> found = employeeRepository.findByEmployeeNo(request.getEmployeeNo());
    String hash = found.isPresent() ? found.get().getPasswordHash() : dummyHash;
    boolean matches = passwordEncoder.matches(request.getPassword(), hash);
    if (!found.isPresent() || !matches) {
      throw new BizException(AuthErrorCode.INVALID_CREDENTIALS, INVALID_CREDENTIALS_MESSAGE);
    }
    Employee employee = found.get();

    Instant issuedAt = Instant.now(clock);
    Instant expiresAt = issuedAt.plus(jwtProperties.getExpiresIn());
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .subject(String.valueOf(employee.getId()))
            .claim("role", employee.getRole().name())
            .issuedAt(issuedAt)
            .expiresAt(expiresAt)
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

    return new LoginResponse(
        token, TOKEN_TYPE, jwtProperties.getExpiresIn().getSeconds(), UserResponse.from(employee));
  }

  /** 토큰은 유효하지만 사원이 삭제된 경우도 401이다. */
  @Transactional(readOnly = true)
  public UserResponse me(Long id) {
    Employee employee =
        employeeRepository
            .findById(id)
            .orElseThrow(() -> new BizException(AuthErrorCode.UNAUTHORIZED, "인증이 필요합니다."));
    return UserResponse.from(employee);
  }
}

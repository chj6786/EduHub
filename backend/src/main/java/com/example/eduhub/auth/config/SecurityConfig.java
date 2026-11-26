package com.example.eduhub.auth.config;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * NFR-03, D-10, D-11: 토큰 검증과 경로별 권한. 직접 만든 필터 없이 oauth2ResourceServer().jwt()만 쓴다. JwtDecoder는
 * JwtConfig에 있어 슬라이스 테스트는 이 클래스만 import하고 디코더를 목으로 대체한다.
 */
@Configuration
public class SecurityConfig {

  @Bean
  public SecurityFilterChain securityFilterChain(
      HttpSecurity http, AuthenticationEntryPoint entryPoint, AccessDeniedHandler deniedHandler)
      throws Exception {
    http.csrf()
        .disable() // Bearer 헤더 토큰만 쓴다
        .sessionManagement()
        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
        .and()
        .authorizeHttpRequests(
            auth ->
                auth
                    // 규칙은 위에서부터 처음 맞는 것이 적용된다. GET 공개가 ADMIN 규칙보다 앞에 있어야 한다 (D-11).
                    .antMatchers(POST, "/api/auth/login")
                    .permitAll()
                    .antMatchers(GET, "/api/v1/courses/**")
                    .permitAll()
                    .antMatchers(
                        "/api/health", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                    .permitAll()
                    .antMatchers("/api/v1/courses/**")
                    .hasRole("ADMIN")
                    .antMatchers("/api/v1/admin/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(
            rs ->
                rs.jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter()))
                    .authenticationEntryPoint(entryPoint))
        .exceptionHandling(
            e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler));
    return http.build();
  }

  /** role 클레임을 ROLE_ 접두사 권한으로 바꾼다 (hasRole("ADMIN")과 맞춘다). */
  private JwtAuthenticationConverter roleConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName("role");
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }
}

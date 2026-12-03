package com.example.eduhub.common.config;

import com.example.corp.common.auth.CurrentUser;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.ArrayList;
import org.springdoc.core.SpringDocUtils;
import org.springdoc.core.customizers.OpenApiCustomiser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Configuration
public class OpenApiConfig {

  private static final String BEARER_SCHEME = "bearerAuth";

  static {
    // NFR-04: 인증 주체(Jwt)는 Authorization 헤더에서 오므로 요청 파라미터로 노출하지 않는다.
    SpringDocUtils.getConfig().addAnnotationsToIgnore(AuthenticationPrincipal.class);
    // OPS-07: CurrentUser는 corp-common 리졸버가 채우므로 요청 파라미터로 노출하지 않는다.
    SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
  }

  /** 공개 API는 문서상 bearer 요구를 뺀다. 이 목록은 SecurityConfig의 permitAll과 같아야 한다 (NFR-04, D-11). */
  @Bean
  public OpenApiCustomiser publicEndpointsCustomiser() {
    return openApi -> {
      if (openApi.getPaths() == null) {
        return;
      }
      openApi
          .getPaths()
          .forEach(
              (path, item) -> {
                if ("/api/auth/login".equals(path)) {
                  clearSecurity(item.getPost());
                } else if ("/api/health".equals(path)) {
                  clearSecurity(item.getGet());
                } else if (path.startsWith("/api/v1/courses")) {
                  clearSecurity(item.getGet());
                }
              });
    };
  }

  private static void clearSecurity(io.swagger.v3.oas.models.Operation operation) {
    if (operation != null) {
      operation.setSecurity(new ArrayList<SecurityRequirement>());
    }
  }

  @Bean
  public OpenAPI eduHubOpenApi() {
    // NFR-03: Bearer JWT 인증 방식을 문서에 등록한다. 공개 API는 서버에서 허용하므로 전역 요구만 표시한다.
    return new OpenAPI()
        .info(new Info().title("EduHub API").description("사내 교육과정 조회·수강 신청 시스템").version("v1"))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER_SCHEME,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
  }
}

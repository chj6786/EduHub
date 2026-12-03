package com.example.corp.common.autoconfigure;

import com.example.corp.common.auth.CurrentUserArgumentResolver;
import com.example.corp.common.web.CorpExceptionHandler;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** corp-common 자동 구성. 의존성만 추가하면 예외 처리기와 CurrentUser 리졸버가 등록된다. */
@Configuration
@ConditionalOnWebApplication(type = Type.SERVLET)
public class CorpCommonAutoConfiguration {

  @Bean
  public CorpExceptionHandler corpExceptionHandler() {
    return new CorpExceptionHandler();
  }

  @Configuration
  @ConditionalOnClass(name = "org.springframework.security.oauth2.jwt.Jwt")
  static class CurrentUserConfiguration implements WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
      resolvers.add(new CurrentUserArgumentResolver());
    }
  }
}

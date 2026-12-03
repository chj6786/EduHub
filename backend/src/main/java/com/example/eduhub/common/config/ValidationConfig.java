package com.example.eduhub.common.config;

import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.validation.MessageInterpolatorFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * D-04 시작일 검증({@code @FutureOrPresent})의 "오늘"을 D-07과 같은 서버 Clock(Asia/Seoul) 기준으로 통일한다. 기본
 * ClockProvider는 JVM 시간대를 쓰므로 UTC 서버에서 KST 0~9시에 판정이 어긋난다.
 *
 * <p>Boot의 기본 Validator 빈({@code ValidationAutoConfiguration}, @ConditionalOnMissingBean)을 대신한다.
 */
@Configuration
public class ValidationConfig {

  @Bean
  @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
  public static LocalValidatorFactoryBean defaultValidator(
      ApplicationContext applicationContext, ObjectProvider<Clock> clockProvider) {
    LocalValidatorFactoryBean factoryBean = new LocalValidatorFactoryBean();
    // 기존 메시지 보간 동작 유지(Boot 기본 빈과 동일)
    factoryBean.setMessageInterpolator(
        new MessageInterpolatorFactory(applicationContext).getObject());
    factoryBean.setConfigurationInitializer(
        configuration ->
            configuration.clockProvider(
                () -> clockProvider.getIfAvailable(Clock::systemDefaultZone)));
    return factoryBean;
  }
}

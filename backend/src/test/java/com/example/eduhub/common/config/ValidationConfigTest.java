package com.example.eduhub.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.course.application.SessionRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import javax.validation.ConstraintViolation;
import javax.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** D-04/D-07: 시작일 검증의 "오늘"이 서버 Clock(KST) 기준인지 확인한다. */
class ValidationConfigTest {

  // KST 2099-01-02 01:00 (UTC로는 01-01). 먼 미래로 둬서 기본 ClockProvider(실제 시계)로 되돌리면 실제 날짜와 무관하게 실패한다.
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(ValidationConfig.class)
          .withBean(
              Clock.class,
              () -> Clock.fixed(Instant.parse("2099-01-01T16:00:00Z"), ZoneId.of("Asia/Seoul")));

  @Test
  void todayInKst_isAccepted() {
    runner.run(
        ctx -> {
          Validator validator = ctx.getBean(Validator.class);
          assertThat(validator.validate(request("2099-01-02"))).isEmpty();
        });
  }

  @Test
  void yesterdayInKst_isRejectedWithMessage() {
    runner.run(
        ctx -> {
          Validator validator = ctx.getBean(Validator.class);
          Set<ConstraintViolation<SessionRequest>> violations =
              validator.validate(request("2099-01-01"));
          assertThat(violations)
              .extracting(ConstraintViolation::getMessage)
              .containsExactly("시작일은 오늘 이후여야 합니다.");
        });
  }

  @Test
  void replacesBootDefaultValidator() {
    runner
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
        .run(
            ctx -> {
              assertThat(ctx.getBeansOfType(Validator.class)).hasSize(1);
              assertThat(ctx.getBean(Validator.class).validate(request("2099-01-01"))).isNotEmpty();
            });
  }

  private SessionRequest request(String startDate) {
    return new SessionRequest(LocalDate.parse(startDate), "본사", 10);
  }
}

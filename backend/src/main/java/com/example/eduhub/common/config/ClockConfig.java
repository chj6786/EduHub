package com.example.eduhub.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** FR-04: 신청 마감·신청 시각 계산에 쓰는 Clock. 테스트에서 고정 Clock으로 바꿀 수 있다. */
@Configuration
public class ClockConfig {

  @Bean
  public Clock clock() {
    return Clock.systemDefaultZone();
  }
}

package com.example.eduhub.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** FR-04: 신청 마감·신청 시각 계산에 쓰는 Clock. 테스트에서 고정 Clock으로 바꿀 수 있다. */
@Configuration
public class ClockConfig {

  @Bean
  public Clock clock() {
    // 서버 시간대가 UTC여도 D-07 "오늘"(신청 마감 기준)이 9시간 어긋나지 않도록 한국 시간대로 고정한다.
    return Clock.system(ZoneId.of("Asia/Seoul"));
  }
}

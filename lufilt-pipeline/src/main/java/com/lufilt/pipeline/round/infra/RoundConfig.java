package com.lufilt.pipeline.round.infra;

import com.lufilt.pipeline.round.application.RoundJobProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 회차 작업 설정과 실행기. 설계: docs/design/arch-1.4-round-flow.md */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RoundJobProperties.class)
class RoundConfig {

    /** 수집 작업 실행. 작업끼리 서로 막지 않게 가상 스레드. 종료 때는 중단(남은 RUNNING은 다음 회차가 FAILED로 정리) */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService roundJobExecutor() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("round-job-", 0).factory());
    }

    /** 현재 시각. 테스트는 Clock.fixed로 바꿔 넣음 */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.of(1, ChronoUnit.MICROS));
    }
}

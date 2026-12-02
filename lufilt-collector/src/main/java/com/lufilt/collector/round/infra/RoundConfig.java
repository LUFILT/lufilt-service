package com.lufilt.collector.round.infra;

import com.lufilt.collector.round.application.CollectionRunStore;
import com.lufilt.collector.round.application.RoundCollectionJob;
import com.lufilt.collector.round.application.RoundRunStore;
import com.lufilt.collector.round.application.RoundStarter;
import com.lufilt.collector.round.domain.CollectionJob;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 회차 시작과 수집 작업 실행. 설계: docs/design/arch-1.4-round-flow.md */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RoundConfig.RoundJobProperties.class)
class RoundConfig {

    /**
     * 회차 작업 주기(15분의 배수). 배압 때 CHART를 30분으로 늘림(설계 1.6)
     *
     * @param periods 작업 종류별 주기. 기본값은 application.yml
     */
    @ConfigurationProperties("lufilt.collector.round")
    record RoundJobProperties(Map<CollectionJob, Duration> periods) {

        /** 회차 작업 4개 모두 주기가 있어야 뜸(설정 오타를 시작할 때 잡음) */
        RoundJobProperties {
            var given = periods == null ? Map.<CollectionJob, Duration>of() : periods;
            var missing = Arrays.stream(CollectionJob.values())
                    .filter(CollectionJob::isRoundJob)
                    .filter(job -> given.get(job) == null)
                    .toList();
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("lufilt.collector.round.periods에 주기가 없음: " + missing);
            }
            periods = Map.copyOf(given);
        }
    }

    @Bean
    RoundRunStore roundRunStore(JdbcClient jdbc) {
        return new JdbcRoundRunStore(jdbc);
    }

    @Bean
    CollectionRunStore collectionRunStore(JdbcClient jdbc) {
        return new JdbcCollectionRunStore(jdbc);
    }

    /** 수집 작업 실행. 작업끼리 서로 막지 않게 가상 스레드. 종료 때는 중단(남은 RUNNING은 다음 회차가 FAILED로 정리) */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService roundJobExecutor() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("round-job-", 0).factory());
    }

    @Bean
    RoundStarter roundStarter(RoundRunStore rounds, CollectionRunStore runs, ObjectProvider<RoundCollectionJob> jobs,
                              RoundJobProperties properties, ExecutorService roundJobExecutor) {
        return new RoundStarter(rounds, runs, jobs.orderedStream().toList(), properties.periods(),
                roundJobExecutor, Clock.systemUTC());
    }

    @Bean
    RoundScheduler roundScheduler(RoundStarter starter) {
        return new RoundScheduler(starter);
    }
}

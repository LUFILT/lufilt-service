package com.lufilt.worker.messaging.infra;

import com.lufilt.common.consume.ProcessedEventHandler;
import com.lufilt.common.consume.RetryTopics;
import com.lufilt.common.event.KafkaTopics;
import com.lufilt.common.outbox.OutboxPublisher;
import com.lufilt.common.outbox.OutboxWriter;
import com.lufilt.common.pg.PgNotificationListener;
import com.lufilt.common.retention.MessagingCleanup;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.retrytopic.RetryTopicConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.UUID;

/** 발행 토픽 생성, outbox 쓰기·발행, 멱등 소비·재시도 토픽, Pod의 LISTEN 연결, 기한 지난 기록 정리.
 * 설계: docs/design/arch-1.5-kafka.md, core-3.6-db-load.md, core-3.5-retention.md */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT30M")
class MessagingConfig {

    /** lufilt-worker의 outbox 스키마 */
    static final String OUTBOX_SCHEMA = "analysis";

    /** 이 서비스가 발행하는 토픽. 브로커 자동 생성을 끄므로 여기서 만든다(설계 파티션 수) */
    @Bean
    KafkaAdmin.NewTopics publishedTopics() {
        return KafkaTopics.newTopics(KafkaTopics.ROUND_ANALYZED, KafkaTopics.TOPIC_MERGED, KafkaTopics.COMMAND_APPLIED);
    }

    /** Pod당 LISTEN 전용 연결 1개(커넥션 풀 밖). 채널별로 나눠 씀 */
    @Bean
    PgNotificationListener pgNotificationListener(DataSourceProperties properties) {
        var dataSource = properties.initializeDataSourceBuilder().type(SimpleDriverDataSource.class).build();
        return new PgNotificationListener(dataSource, Duration.ofSeconds(5));
    }

    @Bean
    OutboxWriter outboxWriter(JdbcClient jdbc, JsonMapper json) {
        return new OutboxWriter(jdbc, json, OUTBOX_SCHEMA);
    }

    @Bean
    OutboxPublisher outboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka, PgNotificationListener listener,
                                    @Value("${HOSTNAME:${spring.application.name}}") String host,
                                    @Value("${lufilt.outbox.batch-size:100}") int batchSize,
                                    @Value("${lufilt.outbox.poll-interval:10s}") Duration pollInterval,
                                    @Value("${spring.lifecycle.timeout-per-shutdown-phase}") Duration shutdownTimeout) {
        // 같은 이름으로 다시 뜬 프로세스와 구분하려고 무작위 값을 붙임(claimed_by 64자 이하)
        var instanceId = (host.length() > 55 ? host.substring(0, 55) : host) + "-" + UUID.randomUUID().toString().substring(0, 8);
        return new OutboxPublisher(jdbc, kafka, listener, OUTBOX_SCHEMA, instanceId,
                new OutboxPublisher.Settings(batchSize, pollInterval, shutdownTimeout));
    }

    /** 레코드 리스너용 멱등 소비(processed_event). 수집 토픽 묶음 리스너는 따로(consumer_offset·failed_event) */
    @Bean
    ProcessedEventHandler processedEventHandler(JdbcClient jdbc, PlatformTransactionManager txManager, JsonMapper json,
                                                @Value("${spring.kafka.consumer.group-id}") String consumerGroup) {
        return new ProcessedEventHandler(jdbc, txManager, json, OUTBOX_SCHEMA, consumerGroup);
    }

    /** 모든 레코드 리스너에 적용: 1분·10분 뒤 재시도, 그래도 실패하면 DLT */
    @Bean
    RetryTopicConfiguration retryTopicConfiguration(KafkaTemplate<String, String> kafka,
                                                    @Value("${lufilt.kafka.retry.first-delay:1m}") Duration firstDelay) {
        return RetryTopics.configuration(kafka, firstDelay);
    }

    /** @Scheduled 작업 중복 실행 방지. 이 서비스 스키마의 shedlock 표 */
    @Bean
    LockProvider lockProvider(JdbcTemplate jdbcTemplate) {
        return MessagingCleanup.lockProvider(jdbcTemplate, OUTBOX_SCHEMA);
    }

    /** 발행된 outbox 3일, 소비 기록 7일 뒤 삭제(1시간마다) */
    @Bean
    MessagingCleanup messagingCleanup(JdbcClient jdbc,
                                      @Value("${lufilt.retention.messaging.batch-size:5000}") int batchSize) {
        return new MessagingCleanup(jdbc, OUTBOX_SCHEMA, batchSize);
    }
}

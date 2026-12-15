package com.lufilt.messaging.config;

import com.lufilt.messaging.consumer.ProcessedEventHandler;
import com.lufilt.messaging.consumer.RetryTopics;
import com.lufilt.messaging.consumer.repository.JdbcProcessedEventRepository;
import com.lufilt.messaging.consumer.repository.ProcessedEventRepository;
import com.lufilt.messaging.outbox.OutboxPublisher;
import com.lufilt.messaging.outbox.OutboxPublisherSettings;
import com.lufilt.messaging.outbox.OutboxWriter;
import com.lufilt.messaging.outbox.repository.JdbcOutboxRepository;
import com.lufilt.messaging.outbox.repository.OutboxRepository;
import com.lufilt.messaging.pg.PgNotificationListener;
import com.lufilt.messaging.retention.MessagingCleanup;
import com.lufilt.messaging.retention.repository.JdbcMessagingCleanupRepository;
import com.lufilt.messaging.retention.repository.MessagingCleanupRepository;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.retrytopic.RetryTopicConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.UUID;

/**
 * 서비스 공통 메시징 빈: outbox 쓰기, 발행, 멱등 소비, 재시도 토픽, Pod의 LISTEN 연결, 기한 지난 기록 정리.
 * 서비스 설정에서 @Import로 불러 씀. 설정은 {@link MessagingProperties}.
 * 설계: docs/design/arch-1.5-kafka.md, core-3.6-db-load.md, core-3.5-retention.md
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MessagingProperties.class)
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT30M")
public class LufiltMessagingConfiguration {

    /** Pod당 LISTEN 전용 연결 1개(커넥션 풀 밖). 채널별로 나눠 씀 */
    @Bean
    PgNotificationListener pgNotificationListener(DataSourceProperties dataSourceProperties) {
        DataSource dataSource = dataSourceProperties.initializeDataSourceBuilder().type(SimpleDriverDataSource.class).build();
        return new PgNotificationListener(dataSource, Duration.ofSeconds(5));
    }

    @Bean
    OutboxRepository outboxRepository(JdbcClient jdbc, MessagingProperties properties) {
        return new JdbcOutboxRepository(jdbc, properties.schema());
    }

    @Bean
    OutboxWriter outboxWriter(OutboxRepository outbox, JsonMapper json) {
        return new OutboxWriter(outbox, json);
    }

    @Bean
    OutboxPublisher outboxPublisher(OutboxRepository outbox, KafkaTemplate<String, String> kafka,
                                    PgNotificationListener listener, MessagingProperties properties) {
        MessagingProperties.Outbox settings = properties.outbox();
        return new OutboxPublisher(outbox, kafka, listener, instanceId(properties.instanceName()),
                new OutboxPublisherSettings(settings.batchSize(), settings.pollInterval(), settings.shutdownTimeout()));
    }

    @Bean
    ProcessedEventRepository processedEventRepository(JdbcClient jdbc, MessagingProperties properties) {
        return new JdbcProcessedEventRepository(jdbc, properties.schema());
    }

    /** 레코드 리스너용 멱등 소비(processed_event). 수집 토픽 묶음 리스너는 따로(consumer_offset, failed_event) */
    @Bean
    ProcessedEventHandler processedEventHandler(ProcessedEventRepository processedEvents, TransactionTemplate tx,
                                                JsonMapper json, MessagingProperties properties) {
        return new ProcessedEventHandler(processedEvents, tx, json, properties.consumerGroup());
    }

    /** 모든 레코드 리스너에 적용: 1분, 10분 뒤 재시도, 그래도 실패하면 DLT */
    @Bean
    RetryTopicConfiguration retryTopicConfiguration(KafkaTemplate<String, String> kafka, MessagingProperties properties) {
        return RetryTopics.configuration(kafka, properties.retry().firstDelay());
    }

    /** @Scheduled 작업 중복 실행 방지. 이 서비스 스키마의 shedlock 표 */
    @Bean
    LockProvider lockProvider(JdbcTemplate jdbcTemplate, MessagingProperties properties) {
        return MessagingCleanup.lockProvider(jdbcTemplate, properties.schema());
    }


    @Bean
    MessagingCleanupRepository messagingCleanupRepository(JdbcClient jdbc, MessagingProperties properties) {
        return new JdbcMessagingCleanupRepository(jdbc, properties.schema());
    }

    /** 기한 지난 발행 outbox와 소비 기록 삭제(1시간마다). 기한은 lufilt.messaging.retention */
    @Bean
    MessagingCleanup messagingCleanup(MessagingCleanupRepository cleanups, MessagingProperties properties) {
        MessagingProperties.Retention retention = properties.retention();
        return new MessagingCleanup(cleanups, retention.outbox(), retention.processed(), retention.batchSize());
    }

    /** 같은 이름으로 다시 뜬 프로세스와 구분하려고 무작위 값을 붙임(claimed_by 64자 이하) */
    private static String instanceId(String instanceName) {
        String prefix = instanceName.length() > 55 ? instanceName.substring(0, 55) : instanceName;
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
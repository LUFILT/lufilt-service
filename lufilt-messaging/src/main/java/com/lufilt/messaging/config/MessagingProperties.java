package com.lufilt.messaging.config;

import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.outbox.OutboxSchemas;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Objects;

/**
 * 서비스 공통 메시징 설정(lufilt.messaging)
 *
 * @param schema        outbox, 소비 기록, shedlock이 있는 서비스 스키마
 * @param instanceName  발행기 선점 표시의 앞부분. 보통 Pod 이름
 * @param consumerGroup 멱등 소비 기록의 컨슈머 그룹
 */
@ConfigurationProperties(prefix = "lufilt.messaging")
public record MessagingProperties(
        String schema,
        String instanceName,
        String consumerGroup,
        @DefaultValue Outbox outbox,
        @DefaultValue Retry retry,
        @DefaultValue Retention retention) {

    public MessagingProperties {
        OutboxSchemas.requireValid(schema);
        Objects.requireNonNull(instanceName, "lufilt.messaging.instance-name");
        Objects.requireNonNull(consumerGroup, "lufilt.messaging.consumer-group");
    }

    /** outbox 발행기: 한 번에 선점할 행 수, 알림이 없을 때 확인 주기, 종료 때 ACK 대기 최대 시간 */
    public record Outbox(@DefaultValue("100") int batchSize,
                         @DefaultValue("10s") Duration pollInterval,
                         @DefaultValue("45s") Duration shutdownTimeout) {
    }

    /** 레코드 리스너 재시도: 첫 재시도 간격(두 번째는 10배) */
    public record Retry(@DefaultValue("1m") Duration firstDelay) {
    }

    /** 정리 작업 한 번에 지우는 행 수 */
    public record Retention(@DefaultValue("5000") int batchSize,
                            @DefaultValue("7d") Duration outbox,
                            @DefaultValue("14d") Duration processed) {
        public Retention {
            if (processed.compareTo(KafkaTopics.RETENTION) <= 0) {
                throw new IllegalArgumentException(
                        "lufilt.messaging.retention.processed는 토픽 보관(" + KafkaTopics.RETENTION + ")보다 길어야 함: " + processed);
            }
        }
    }
}
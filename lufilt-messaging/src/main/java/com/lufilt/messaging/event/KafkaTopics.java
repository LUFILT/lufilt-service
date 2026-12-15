package com.lufilt.messaging.event;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

import java.time.Duration;
import java.util.Arrays;

/**
 * Kafka 토픽 도구: 토픽 이름과 파티션 수({@link Topic}), 보관 기한, 토픽 생성. 설계: docs/design/arch-1.5-kafka.md
 * 토픽 이름과 파티션 수는 각 서비스의 토픽 클래스에 둔다(설계 1.10).
 * 브로커 자동 생성은 끄므로 발행하는 서비스가 {@link #newTopics}로 자기가 발행하는 토픽을 만든다.
 * 복제 수는 브로커 기본값을 쓴다.
 */
public final class KafkaTopics {

    /** @param partitions 설계 표의 파티션 수 */
    public record Topic(String name, int partitions) {
    }

    /** 토픽 보관 기한(설계 core-3.5). 소비 기록 보관은 이보다 길어야 함(MessagingProperties에서 검사) */
    public static final Duration RETENTION = Duration.ofDays(7);
    private KafkaTopics() {
    }

    /** 서비스 설정에서 빈으로 등록함. KafkaAdmin이 시작할 때 없는 토픽을 만듦(이미 있는 토픽은 무시함) */
    public static KafkaAdmin.NewTopics newTopics(Topic... topics) {
        return new KafkaAdmin.NewTopics(Arrays.stream(topics)
                .map(t -> TopicBuilder.name(t.name())
                        .partitions(t.partitions())
                        .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(RETENTION.toMillis()))
                        .build())
                .toArray(NewTopic[]::new));
    }
}

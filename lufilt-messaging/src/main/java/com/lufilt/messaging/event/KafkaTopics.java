package com.lufilt.messaging.event;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

import java.time.Duration;
import java.util.Arrays;

/**
 * 서비스가 주고받는 Kafka 토픽과 파티션 수. 설계: docs/design/arch-1.5-kafka.md
 * 브로커 자동 생성은 끄므로 발행하는 서비스가 {@link #newTopics}로 자기가 발행하는 토픽을 만든다.
 * 복제 수는 브로커 기본값을 쓴다.
 */
public final class KafkaTopics {

    /** @param partitions 설계 표의 파티션 수 */
    public record Topic(String name, int partitions) {
    }

    /** collector → worker(정제). 키 platform:externalId */
    public static final Topic ITEM_COLLECTED = new Topic("collection.item-collected.v1", 6);
    /** collector → worker(통계 저장). 키 platform:externalId */
    public static final Topic VIDEO_STATS_POLLED = new Topic("collection.video-stats-polled.v1", 6);
    /** collector → worker(회차 판정). 키 roundAt */
    public static final Topic ROUND_CLOSED = new Topic("collection.round-closed.v1", 1);
    /** worker → api(회차 반영). 키 roundAt */
    public static final Topic ROUND_ANALYZED = new Topic("analysis.round-analyzed.v1", 1);
    /** worker → api(관심 목록 이전, 캐시 비우기). 키 병합 전 topicId */
    public static final Topic TOPIC_MERGED = new Topic("discovery.topic-merged.v1", 1);
    /** api → api(일 집계). 키 workspaceId */
    public static final Topic USAGE_RECORDED = new Topic("billing.usage-recorded.v1", 1);
    /** api → worker, collector. 키 targetService */
    public static final Topic COMMAND_ISSUED = new Topic("admin.command-issued.v1", 1);
    /** worker, collector → api(명령 결과 기록). 키 commandId */
    public static final Topic COMMAND_APPLIED = new Topic("admin.command-applied.v1", 1);
    /** api → collector(재생 가능 여부 재확인). 키 platform:externalId */
    public static final Topic PLAYBACK_REPORTED = new Topic("account.playback-reported.v1", 1);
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

package com.lufilt.pipeline.messaging.application;

import com.lufilt.messaging.event.KafkaTopics;

/**
 * lufilt-pipeline이 발행하는 Kafka 토픽과 파티션 수. 설계: docs/design/arch-1.5-kafka.md
 * 발행하는 서비스가 토픽을 만든다(MessagingConfig). 구독하는 서비스는 같은 이름을 자기 토픽 클래스에 둔다.
 */
public final class PipelineTopics {

    /** 수집 → 정제. 키 platform:externalId */
    public static final KafkaTopics.Topic ITEM_COLLECTED = new KafkaTopics.Topic("collection.item-collected.v1", 6);
    /** 수집 → 통계 저장. 키 platform:externalId */
    public static final KafkaTopics.Topic VIDEO_STATS_POLLED = new KafkaTopics.Topic("collection.video-stats-polled.v1", 6);
    /** 수집 → 회차 판정. 키 roundAt */
    public static final KafkaTopics.Topic ROUND_CLOSED = new KafkaTopics.Topic("collection.round-closed.v1", 1);
    /** pipeline → api(회차 반영). 키 roundAt */
    public static final KafkaTopics.Topic ROUND_ANALYZED = new KafkaTopics.Topic("analysis.round-analyzed.v1", 1);
    /** pipeline → api(관심 목록 이전, 캐시 비우기). 키 병합 전 topicId */
    public static final KafkaTopics.Topic TOPIC_MERGED = new KafkaTopics.Topic("discovery.topic-merged.v1", 1);
    /** pipeline → api(명령 결과 기록). 키 commandId */
    public static final KafkaTopics.Topic COMMAND_APPLIED = new KafkaTopics.Topic("admin.command-applied.v1", 1);

    private PipelineTopics() {
    }
}

package com.lufilt.api.messaging.application;

import com.lufilt.messaging.event.KafkaTopics;

/**
 * lufilt-api가 발행하는 Kafka 토픽과 파티션 수. 설계: docs/design/arch-1.5-kafka.md
 * 발행하는 서비스가 토픽을 만든다(MessagingConfig). 구독하는 서비스는 같은 이름을 자기 토픽 클래스에 둔다.
 */
public final class ApiTopics {

    /** api → api(일 집계). 키 workspaceId */
    public static final KafkaTopics.Topic USAGE_RECORDED = new KafkaTopics.Topic("billing.usage-recorded.v1", 1);
    /** api → pipeline(정책 플래그 변경 포함). 키 targetService */
    public static final KafkaTopics.Topic COMMAND_ISSUED = new KafkaTopics.Topic("admin.command-issued.v1", 1);
    /** api → pipeline(재생 가능 여부 재확인). 키 platform:externalId */
    public static final KafkaTopics.Topic PLAYBACK_REPORTED = new KafkaTopics.Topic("account.playback-reported.v1", 1);

    private ApiTopics() {
    }
}

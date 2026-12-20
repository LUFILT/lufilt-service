package com.lufilt.pipeline.messaging.application;

import com.lufilt.messaging.event.EventEnvelope;
import com.lufilt.messaging.event.KafkaTopics;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 수집 이벤트를 outbox 없이 바로 발행(설계 1.5). 건수가 많아 outbox를 거치지 않음 */
public interface CollectedEventPublisher {

    /** 모든 봉투가 브로커 ACK를 받으면 정상 완료. 하나라도 실패하면 예외로 완료 */
    <T extends CollectedEvent> CompletableFuture<Void> publish(KafkaTopics.Topic topic, List<EventEnvelope<T>> events);
}

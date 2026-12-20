package com.lufilt.pipeline.messaging.infra;

import com.lufilt.messaging.event.EventEnvelope;
import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.pipeline.messaging.application.CollectedEvent;
import com.lufilt.pipeline.messaging.application.CollectedEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 본문은 outbox와 같은 JSON({eventId, type, occurredAt, data}). 프로듀서는 acks=all, 멱등(lufilt-messaging.yml) */
@Component
@RequiredArgsConstructor
class KafkaCollectedEventPublisher implements CollectedEventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;

    @Override
    public <T extends CollectedEvent> CompletableFuture<Void> publish(KafkaTopics.Topic topic,
                                                                     List<EventEnvelope<T>> events) {
        List<CompletableFuture<?>> acks = new ArrayList<>();
        for (EventEnvelope<T> event : events) {
            try {
                acks.add(kafka.send(topic.name(), event.data().messageKey(), json.writeValueAsString(event)));
            } catch (RuntimeException e) {
                acks.add(CompletableFuture.failedFuture(e));
                break;
            }
        }
        return CompletableFuture.allOf(acks.toArray(new CompletableFuture<?>[0]));
    }
}

package com.lufilt.messaging.testing;

import com.lufilt.messaging.consumer.ProcessedEventHandler;
import com.lufilt.messaging.event.KafkaTopics;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaAdmin;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 왕복 테스트용 레코드 리스너. 서비스의 ProcessedEventHandler와 재시도 토픽 설정을 그대로 쓴다.
 * 받은 횟수(deliveries)와 실제 처리한 횟수(processed)를 이벤트별로 센다.
 * data.failTimes번째 받을 때까지는 일부러 실패한다(재시도, DLT 확인용).
 * 테스트 토픽은 서비스 토픽처럼 NewTopic으로 만든다(브로커 자동 생성을 끔).
 */
public class RoundTripListener {

    public static final String TOPIC = "test.round-trip.v1";
    public static final String TYPE = "test.round-trip.v1";

    /** @param failTimes 처음 몇 번 받을 때 실패할지 */
    public record Data(int failTimes) {
    }

    @Bean
    static KafkaAdmin.NewTopics roundTripTopic() {
        return KafkaTopics.newTopics(new KafkaTopics.Topic(TOPIC, 1));
    }

    private final ProcessedEventHandler handler;
    private final JsonMapper json;
    private final Map<UUID, AtomicInteger> deliveries = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicInteger> processed = new ConcurrentHashMap<>();

    public RoundTripListener(ProcessedEventHandler handler, JsonMapper json) {
        this.handler = handler;
        this.json = json;
    }

    @KafkaListener(topics = TOPIC)
    public void onMessage(String message) {
        var eventId = UUID.fromString(json.readTree(message).get("eventId").asString());
        int delivery = count(deliveries, eventId).incrementAndGet();
        handler.handle(message, Data.class, envelope -> {
            if (delivery <= envelope.data().failTimes()) {
                throw new IllegalStateException("의도한 실패 delivery=" + delivery);
            }
            count(processed, eventId).incrementAndGet();
        });
    }

    public int deliveries(UUID eventId) {
        return count(deliveries, eventId).get();
    }

    public int processed(UUID eventId) {
        return count(processed, eventId).get();
    }

    private static AtomicInteger count(Map<UUID, AtomicInteger> counts, UUID eventId) {
        return counts.computeIfAbsent(eventId, k -> new AtomicInteger());
    }
}

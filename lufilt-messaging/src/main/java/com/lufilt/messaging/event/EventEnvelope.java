package com.lufilt.messaging.event;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 서비스 간 Kafka 메시지의 공통 봉투. 소비자는 eventId로 중복을 거른다.
 * eventId는 outbox 행의 event_id(DB의 uuidv7())와 같다.
 * 설계: docs/design/arch-1.5-kafka.md
 *
 * @param eventId    이벤트 ID
 * @param type       이벤트 종류
 * @param occurredAt 업무상 일이 일어난 시각
 * @param data       이벤트 내용
 */
public record EventEnvelope<T>(UUID eventId, String type, Instant occurredAt, T data) {

    public EventEnvelope {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(data, "data");
        if (type.isBlank()) {
            throw new IllegalArgumentException("type이 비어 있음");
        }
    }
}

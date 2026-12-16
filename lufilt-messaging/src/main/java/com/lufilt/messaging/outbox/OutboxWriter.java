package com.lufilt.messaging.outbox;

import com.lufilt.messaging.outbox.repository.OutboxRepository;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

/**
 * <p>
 * payload는 이벤트 봉투(eventId, type, occurredAt, data)이고 eventId는 행의 event_id(uuidv7())와 같다.
 * 같은 트랜잭션에서 pg_notify('outbox_' || 스키마)를 보내 커밋되면 발행기를 깨운다.
 * 설계: docs/design/arch-1.5-kafka.md
 */
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxRepository outbox;
    private final JsonMapper json;

    /**
     * @param topic      Kafka 토픽
     * @param key        파티션 키
     * @param type       이벤트 종류
     * @param occurredAt 업무상 일이 일어난 시각
     * @param data       이벤트 내용 (JSON)
     * @return 이벤트 ID
     */
    public UUID append(@NonNull String topic, @NonNull String key, @NonNull String type, @NonNull Instant occurredAt,
                       @NonNull Object data) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("outbox는 업무 데이터와 같은 트랜잭션 안에서만 씀");
        }
        UUID eventId = outbox.insert(
                topic,
                key,
                type,
                occurredAt,
                json.writeValueAsString(data));
        // 알림은 커밋될 때 전달됨(롤백되면 사라짐)
        outbox.notifyPublisher();
        return eventId;
    }
}
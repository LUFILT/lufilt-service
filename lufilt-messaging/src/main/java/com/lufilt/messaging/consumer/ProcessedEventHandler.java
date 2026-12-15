package com.lufilt.messaging.consumer;

import com.lufilt.messaging.consumer.repository.ProcessedEventRepository;
import com.lufilt.messaging.event.EventEnvelope;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * 레코드 리스너용 멱등 소비 도우미. 설계: docs/design/arch-1.5-kafka.md
 * <p>
 * 한 트랜잭션에서 processed_event 기록(이미 있으면 건너뜀) → 업무 처리(후속 outbox 저장 포함) → 커밋
 * 오프셋은 리스너가 정상으로 끝난 뒤 커밋됨(ack-mode record), 그사이 종료되면 같은 이벤트를 다시 받지만 업무 처리는 한 번만 됨
 * 처리 중 예외는 롤백하고 그대로 던져 재시도 토픽으로 보낸다(로그만 남기고 삼키지 않음).
 * <p>
 * 수집 토픽 묶음 리스너(consumer_offset, failed_event)는 worker 전용
 * DB 작업은 {@link ProcessedEventRepository}가 맡음.
 */
public class ProcessedEventHandler {

    private final ProcessedEventRepository processedEvents;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final String consumerGroup;

    /**
     * @param processedEvents 서비스 스키마의 processed_event 저장소
     * @param tx              같은 DataSource의 트랜잭션(스프링 부트가 만든 빈)
     * @param consumerGroup   Kafka 컨슈머 그룹(60자 이하)
     */
    public ProcessedEventHandler(ProcessedEventRepository processedEvents, TransactionTemplate tx, JsonMapper json,
                                 String consumerGroup) {
        this.processedEvents = Objects.requireNonNull(processedEvents, "processedEvents");
        this.tx = Objects.requireNonNull(tx, "tx");
        this.json = Objects.requireNonNull(json, "json");
        this.consumerGroup = requireConsumerGroup(consumerGroup);
    }

    /** processed_event.consumer_group 컬럼 길이(60자)에 맞는지 확인 */
    private static String requireConsumerGroup(String consumerGroup) {
        if (consumerGroup == null || consumerGroup.isBlank() || consumerGroup.length() > 60) {
            throw new IllegalArgumentException("consumerGroup은 1~60자");
        }
        return consumerGroup;
    }

    /**
     * @param message  Kafka 메시지 값(이벤트 봉투 JSON)
     * @param dataType 봉투 data의 타입
     * @param handler  업무 처리. 같은 트랜잭션 안에서 호출됨
     * @return 처리했으면 true, 이미 처리한 이벤트라 건너뛰었으면 false
     */
    public <T> boolean handle(String message, Class<T> dataType, Consumer<EventEnvelope<T>> handler) {
        EventEnvelope<T> envelope = json.readValue(message,
                json.getTypeFactory().constructParametricType(EventEnvelope.class, dataType));
        Boolean processed = tx.execute(status -> {
            if (!processedEvents.markProcessed(consumerGroup, envelope.eventId())) {
                return false;   // 이미 처리한 이벤트
            }
            handler.accept(envelope);
            return true;
        });
        return Boolean.TRUE.equals(processed);
    }

    public String consumerGroup() {
        return consumerGroup;
    }
}
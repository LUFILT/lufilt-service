package com.lufilt.common.consume;

import com.lufilt.common.event.EventEnvelope;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 레코드 리스너용 멱등 소비 도우미. 설계: docs/design/arch-1.5-kafka.md
 * <p>
 * 한 트랜잭션에서 processed_event 기록(이미 있으면 건너뜀) → 업무 처리(후속 outbox 저장 포함) → 커밋.
 * 오프셋은 리스너가 정상으로 끝난 뒤 커밋되므로(ack-mode record), 그사이 종료되면 같은 이벤트를 다시 받지만
 * 업무 처리는 한 번만 된다. 처리 중 예외는 롤백하고 그대로 던져 재시도 토픽으로 보낸다(로그만 남기고 삼키지 않음).
 * <p>
 * 수집 토픽 묶음 리스너(consumer_offset·failed_event)는 worker 전용이라 여기 두지 않는다.
 * 스프링 빈 애너테이션이 없으므로 서비스 설정에서 빈으로 등록한다.
 */
public class ProcessedEventHandler {

    /** V1이 processed_event를 만든 스키마 */
    static final Set<String> SCHEMAS = Set.of("collection", "analysis", "account");

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final String consumerGroup;
    private final String insertSql;

    /**
     * @param jdbc          서비스 커넥션 풀의 JdbcClient
     * @param txManager     같은 DataSource의 트랜잭션 관리자
     * @param schema        processed_event가 있는 서비스 스키마
     * @param consumerGroup Kafka 컨슈머 그룹(60자 이하)
     */
    public ProcessedEventHandler(JdbcClient jdbc, PlatformTransactionManager txManager, JsonMapper json,
                                 String schema, String consumerGroup) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.tx = new TransactionTemplate(Objects.requireNonNull(txManager, "txManager"));
        this.json = Objects.requireNonNull(json, "json");
        if (!SCHEMAS.contains(schema)) {
            throw new IllegalArgumentException("processed_event 스키마가 아님: " + schema);
        }
        this.consumerGroup = Objects.requireNonNull(consumerGroup, "consumerGroup");
        if (consumerGroup.isBlank() || consumerGroup.length() > 60) {
            throw new IllegalArgumentException("consumerGroup은 1~60자");
        }
        this.insertSql = """
                INSERT INTO %s.processed_event (consumer_group, event_id) VALUES (:group, :eventId)
                ON CONFLICT DO NOTHING""".formatted(schema);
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
            int inserted = jdbc.sql(insertSql)
                    .param("group", consumerGroup)
                    .param("eventId", envelope.eventId())
                    .update();
            if (inserted == 0) {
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

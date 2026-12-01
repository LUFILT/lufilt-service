package com.lufilt.common.outbox;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 업무 데이터와 같은 트랜잭션에 outbox 행을 넣는다. 트랜잭션 밖에서 부르면 거부한다.
 * <p>
 * payload는 이벤트 봉투(eventId, type, occurredAt, data)이고 eventId는 행의 event_id(uuidv7())와 같다.
 * 같은 트랜잭션에서 pg_notify('outbox_' || 스키마)를 보내 커밋되면 발행기를 깨운다.
 * 설계: docs/design/arch-1.5-kafka.md
 */
public class OutboxWriter {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final String schema;
    private final String insertSql;

    /**
     * @param jdbc   서비스 커넥션 풀의 JdbcClient(스프링 트랜잭션에 참여)
     * @param schema outbox_event가 있는 서비스 스키마
     */
    public OutboxWriter(JdbcClient jdbc, JsonMapper json, String schema) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.json = Objects.requireNonNull(json, "json");
        this.schema = OutboxSchemas.requireValid(schema);
        this.insertSql = """
                WITH e AS (SELECT uuidv7() AS id)
                INSERT INTO %s.outbox_event (event_id, topic, message_key, payload)
                SELECT e.id, :topic, :key,
                       jsonb_build_object('eventId', e.id, 'type', :type, 'occurredAt', :occurredAt, 'data', CAST(:data AS jsonb))
                  FROM e
                RETURNING event_id""".formatted(this.schema);
    }

    /**
     * @param topic      Kafka 토픽
     * @param key        파티션 키
     * @param type       이벤트 종류
     * @param occurredAt 업무상 일이 일어난 시각
     * @param data       이벤트 내용(JSON으로 바꿈)
     * @return 이벤트 ID
     */
    public UUID append(String topic, String key, String type, Instant occurredAt, Object data) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("outbox는 업무 데이터와 같은 트랜잭션 안에서만 씀");
        }
        var eventId = jdbc.sql(insertSql)
                .param("topic", Objects.requireNonNull(topic, "topic"))
                .param("key", Objects.requireNonNull(key, "key"))
                .param("type", Objects.requireNonNull(type, "type"))
                .param("occurredAt", Objects.requireNonNull(occurredAt, "occurredAt").toString())
                .param("data", json.writeValueAsString(Objects.requireNonNull(data, "data")))
                .query(UUID.class)
                .single();
        // 알림은 커밋될 때 전달됨(롤백되면 사라짐)
        jdbc.sql("SELECT pg_notify(:channel, '')").param("channel", OutboxSchemas.channel(schema)).query().listOfRows();
        return eventId;
    }
}

package com.lufilt.messaging.retention.repository;

import com.lufilt.messaging.outbox.OutboxSchemas;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * 보관 기한 지난 행을 지움.
 * 생성 시각과 같은 값인 UUIDv7 키 범위로 고르고, PK 순서로 limit건씩 지움
 */
public class JdbcMessagingCleanupRepository implements MessagingCleanupRepository {

    private final JdbcClient jdbc;
    private final String schema;

    public JdbcMessagingCleanupRepository(JdbcClient jdbc, String schema) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.schema = OutboxSchemas.requireValid(schema);
    }

    @Override
    public String schema() {
        return schema;
    }

    /** 발행하지 못한 행은 기한이 지나도 남김(복구 뒤 발행) */
    @Override
    public int deleteExpiredOutbox(Duration age, int limit) {
        return jdbc.sql("""
                        DELETE FROM %1$s.outbox_event WHERE event_id IN (
                          SELECT event_id FROM %1$s.outbox_event
                          WHERE published_at IS NOT NULL AND event_id < (SELECT uuidv7(-make_interval(secs => :ageSeconds)))
                          ORDER BY event_id LIMIT :n)""".formatted(schema))
                .param("ageSeconds", age.toSeconds())
                .param("n", limit)
                .update();
    }

    @Override
    public List<String> consumerGroups() {
        return jdbc.sql("SELECT DISTINCT consumer_group FROM %s.processed_event".formatted(schema))
                .query(String.class)
                .list();
    }

    @Override
    public int deleteExpiredProcessed(String consumerGroup, Duration age, int limit) {
        return jdbc.sql("""
                        DELETE FROM %1$s.processed_event WHERE (consumer_group, event_id) IN (
                          SELECT consumer_group, event_id FROM %1$s.processed_event
                          WHERE consumer_group = :g AND event_id < (SELECT uuidv7(-make_interval(secs => :ageSeconds)))
                          ORDER BY event_id LIMIT :n)""".formatted(schema))
                .param("g", consumerGroup)
                .param("ageSeconds", age.toSeconds())
                .param("n", limit)
                .update();
    }
}

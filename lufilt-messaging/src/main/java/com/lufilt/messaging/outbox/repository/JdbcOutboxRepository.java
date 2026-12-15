package com.lufilt.messaging.outbox.repository;

import com.lufilt.messaging.outbox.OutboxRow;
import com.lufilt.messaging.outbox.OutboxSchemas;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** outbox_event를 JdbcClient로 다룸 */
public class JdbcOutboxRepository implements OutboxRepository {

    private final JdbcClient jdbc;
    private final String schema;

    public JdbcOutboxRepository(JdbcClient jdbc, String schema) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.schema = OutboxSchemas.requireValid(schema);
    }

    @Override
    public String schema() {
        return schema;
    }

    @Override
    public UUID insert(String topic, String key, String type, Instant occurredAt, String dataJson) {
        return jdbc.sql("""
                        WITH e AS (SELECT uuidv7() AS id)
                        INSERT INTO %s.outbox_event (event_id, topic, message_key, payload)
                        SELECT e.id, :topic, :key,
                               jsonb_build_object('eventId', e.id, 'type', :type, 'occurredAt', :occurredAt, 'data', CAST(:data AS jsonb))
                          FROM e
                        RETURNING event_id""".formatted(schema))
                .param("topic", topic)
                .param("key", key)
                .param("type", type)
                .param("occurredAt", occurredAt.toString())
                .param("data", dataJson)
                .query(UUID.class)
                .single();
    }

    @Override
    public void notifyPublisher() {
        jdbc.sql("SELECT pg_notify(:channel, '')")
                .param("channel", OutboxSchemas.channel(schema))
                .query()
                .listOfRows();
    }

    @Override
    public List<OutboxRow> claim(String instanceId, Duration lease, int limit) {
        return jdbc.sql("""
                        UPDATE %1$s.outbox_event
                           SET claimed_by = :me, claimed_until = now() + make_interval(secs => :leaseSeconds)
                         WHERE event_id IN (SELECT event_id FROM %1$s.outbox_event
                                             WHERE published_at IS NULL
                                               AND (claimed_until IS NULL OR claimed_until < now())
                                             ORDER BY created_at
                                             LIMIT :limit
                                               FOR UPDATE SKIP LOCKED)
                        RETURNING event_id, topic, message_key, payload::text, created_at""".formatted(schema))
                .param("me", instanceId)
                .param("leaseSeconds", lease.toMillis() / 1000.0)
                .param("limit", limit)
                .query(OutboxRow.class)
                .list();
    }

    /** 이미 발행된 건 누가 선점했든 완료로 기록(기한이 지나 다른 발행기가 가져갔어도 중복 발행을 줄임) */
    @Override
    public void markPublished(UUID eventId) {
        jdbc.sql("""
                        UPDATE %s.outbox_event SET published_at = now(), claimed_by = NULL, claimed_until = NULL
                         WHERE event_id = :id AND published_at IS NULL""".formatted(schema))
                .param("id", eventId)
                .update();
    }

    @Override
    public void release(UUID eventId, String instanceId) {
        jdbc.sql("""
                        UPDATE %s.outbox_event SET claimed_by = NULL, claimed_until = NULL
                         WHERE event_id = :id AND claimed_by = :me AND published_at IS NULL""".formatted(schema))
                .param("id", eventId)
                .param("me", instanceId)
                .update();
    }

    @Override
    public int releaseAll(String instanceId) {
        return jdbc.sql("""
                        UPDATE %s.outbox_event SET claimed_by = NULL, claimed_until = NULL
                         WHERE claimed_by = :me AND published_at IS NULL""".formatted(schema))
                .param("me", instanceId)
                .update();
    }
}
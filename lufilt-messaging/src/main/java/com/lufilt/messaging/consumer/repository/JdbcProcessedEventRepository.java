package com.lufilt.messaging.consumer.repository;

import com.lufilt.messaging.outbox.OutboxSchemas;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Objects;
import java.util.UUID;

/**
 * processed_event를 Jdbc로 저장하는 repository
 */
public class JdbcProcessedEventRepository implements ProcessedEventRepository {
    private final JdbcClient jdbc;
    private final String schema;

    public JdbcProcessedEventRepository(JdbcClient jdbc, String schema) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.schema = OutboxSchemas.requireValid(schema);
    }

    @Override
    public boolean markProcessed(String consumeGroup, UUID eventId) {
        int inserted = jdbc.sql("""
                        INSERT INTO %s.processed_event (consumer_group, event_id) VALUES (:group, :eventId)
                        ON CONFLICT DO NOTHING""".formatted(schema))
                .param("group", consumeGroup)
                .param("eventId", eventId)
                .update();
        return inserted == 1;
    }
}

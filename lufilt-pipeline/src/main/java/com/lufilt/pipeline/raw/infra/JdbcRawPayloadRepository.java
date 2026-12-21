package com.lufilt.pipeline.raw.infra;

import com.lufilt.pipeline.raw.application.RawPayloadRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcRawPayloadRepository implements RawPayloadRepository {

    private final JdbcClient jdbc;

    @Override
    public UUID insertPending(UUID runId, int pageNo, String objectKey, String sha256, int itemCount, Instant collectedAt, Instant expiresAt) {

        return jdbc.sql("""
                        INSERT INTO collection.raw_payload (run_id, page_no, object_key, sha256, item_count, collected_at, expires_at)
                        VALUES (:runId, :pageNo, :objectKey, :sha256, :itemCount, :collectedAt, :expiresAt)
                        RETURNING payload_id""")
                .param("runId", runId)
                .param("pageNo", pageNo)
                .param("objectKey", objectKey)
                .param("sha256", sha256)
                .param("itemCount", itemCount)
                .param("collectedAt", Timestamp.from(collectedAt))
                .param("expiresAt", Timestamp.from(expiresAt))
                .query(UUID.class).single();
    }

    @Override
    public void markStored(UUID payloadId) {
        jdbc.sql("""
                        UPDATE collection.raw_payload
                           SET status = 'STORED'
                         WHERE payload_id = :payloadId AND status = 'PENDING'""")
                .param("payloadId", payloadId)
                .update();
    }

    @Override
    public void markPublished(UUID payloadId, Instant publishedAt) {
        jdbc.sql("""
                        UPDATE collection.raw_payload
                           SET status = 'PUBLISHED', published_at = :publishedAt
                         WHERE payload_id = :payloadId AND status = 'STORED'""")
                .param("publishedAt", Timestamp.from(publishedAt))
                .param("payloadId", payloadId)
                .update();
    }

    @Override
    public int countUnpublished(Instant roundAt) {
        return jdbc.sql("""
                        SELECT count(*) FROM collection.raw_payload p 
                        JOIN collection.collection_run r ON r.run_id = p.run_id
                        WHERE r.round_at = :roundAt AND p.status <> 'PUBLISHED'""")
                .param("roundAt", Timestamp.from(roundAt))
                .query(Integer.class).single();
    }
}

package com.lufilt.pipeline.collection.infra;

import com.lufilt.pipeline.collection.application.CollectionRunRepository;
import com.lufilt.pipeline.collection.domain.CollectionJob;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import com.lufilt.pipeline.collection.domain.RunStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** collection.collection_run. 트랜잭션 없이 문장마다 자동 커밋 */
@Repository
@RequiredArgsConstructor
public class JdbcCollectionRunRepository implements CollectionRunRepository {

    private final JdbcClient jdbc;

    @Override
    public UUID start(Instant roundAt, Platform platform, CollectionJob job, LocalDate quotaDay, Instant startedAt) {
        return jdbc.sql("""
                        INSERT INTO collection.collection_run (round_at, platform, job, quota_day, status, started_at)
                        VALUES (:roundAt, :platform, :job, :quotaDay, 'RUNNING', :startedAt)
                        RETURNING run_id""")
                .param("roundAt", roundAt == null ? null : Timestamp.from(roundAt))
                .param("platform", platform.name())
                .param("job", job.name())
                .param("quotaDay", quotaDay)
                .param("startedAt", Timestamp.from(startedAt))
                .query(UUID.class).single();
    }

    @Override
    public void addPage(UUID runId, int itemCount, int quotaCost) {
        jdbc.sql("""
                        UPDATE collection.collection_run
                           SET page_count = page_count + 1, item_count = item_count + :items, quota_cost = quota_cost + :cost
                         WHERE run_id = :runId""")
                .param("items", itemCount).param("cost", quotaCost).param("runId", runId)
                .update();
    }

    @Override
    public void addQuotaCost(UUID runId, int quotaCost) {
        jdbc.sql("""
                        UPDATE collection.collection_run
                        SET quota_cost = quota_cost + :cost
                        WHERE run_id = :runId""")
                .param("cost", quotaCost)
                .param("runId", runId)
                .update();
    }

    @Override
    public int countRunning(Instant roundAt) {
        return jdbc.sql("""
                        SELECT count(*) FROM collection.collection_run
                        WHERE round_at = :roundAt AND status = 'RUNNING'""")
                .param("roundAt" , Timestamp.from(roundAt))
                .query(Integer.class).single();
    }

    @Override
    public void finish(UUID runId, RunStatus status, ErrorClass errorClass, Instant finishedAt) {
        jdbc.sql("""
                        UPDATE collection.collection_run
                           SET status = :status, error_class = :errorClass, finished_at = :finishedAt
                         WHERE run_id = :runId AND status = 'RUNNING'""")
                .param("status", status.name())
                .param("errorClass", errorClass == null ? null : errorClass.name())
                .param("finishedAt", Timestamp.from(finishedAt))
                .param("runId", runId)
                .update();
    }

    @Override
    public int failRoundRunsStartedBefore(Instant startedBefore, Instant finishedAt) {
        return jdbc.sql("""
                        UPDATE collection.collection_run
                           SET status = 'FAILED', finished_at = :finishedAt
                         WHERE status = 'RUNNING' AND round_at IS NOT NULL AND started_at < :startedBefore""")
                .param("finishedAt", Timestamp.from(finishedAt))
                .param("startedBefore", Timestamp.from(startedBefore))
                .update();
    }
}

package com.lufilt.pipeline.round.infra;

import com.lufilt.pipeline.round.application.RoundRunRepository;
import com.lufilt.pipeline.round.domain.PartitionEndOffset;
import com.lufilt.pipeline.round.domain.Round;
import com.lufilt.pipeline.round.domain.RoundStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * collection.round_run
 */
@Repository
@RequiredArgsConstructor
public class JdbcRoundRunRepository implements RoundRunRepository {

    private final JdbcClient jdbc;

    @Override
    public boolean createIfAbsent(Round round) {
        return jdbc.sql("""
                        INSERT INTO collection.round_run (round_at, cutoff_at, status)
                        VALUES (:roundAt, :cutoffAt, 'COLLECTING')
                        ON CONFLICT (round_at) DO NOTHING""")
                .param("roundAt", Timestamp.from(round.roundAt()))
                .param("cutoffAt", Timestamp.from(round.cutoffAt()))
                .update() == 1;
    }

    @Override
    public List<Round> findUnclosed(Instant since, Instant now) {
        return jdbc.sql("""
                    SELECT round_at FROM collection.round_run
                     WHERE status = 'COLLECTING' AND round_at >= :since AND cutoff_at <= :now
                     ORDER BY round_at""")
                .param("since", Timestamp.from(since))
                .param("now", Timestamp.from(now))
                .query((rs, rowNum) -> new Round(rs.getTimestamp("round_at").toInstant()))
                .list();
    }

    @Override
    public boolean close(Instant roundAt, RoundStatus status, int runningJobs, int unpublishedPages, Instant closedAt) {
        return jdbc.sql("""
                        UPDATE collection.round_run
                           SET status = :status,
                               closed_at = :closedAt,
                               detail = jsonb_build_object('runningJobs', CAST(:runningJobs AS integer),
                                                           'unpublishedPages', CAST(:unpublishedPages AS integer))
                         WHERE round_at = :roundAt AND status = 'COLLECTING'""")
                .param("status", status.name())
                .param("closedAt", Timestamp.from(closedAt))
                .param("runningJobs", runningJobs)
                .param("unpublishedPages", unpublishedPages)
                .param("roundAt", Timestamp.from(roundAt))
                .update() == 1;
    }

    @Override
    public void saveEndOffsets(Instant roundAt, List<PartitionEndOffset> endOffsets) {
        for (PartitionEndOffset endOffset : endOffsets) {
            jdbc.sql("""
                            
                           INSERT INTO collection.round_offset (round_at, topic, partition_no, topic_uuid, end_offset)
                           VALUES (:roundAt, :topic, :partition, :topicId, :endOffset)""")
                    .param("roundAt", Timestamp.from(roundAt))
                    .param("topic", endOffset.topic())
                    .param("partition", endOffset.partition())
                    .param("topicId", endOffset.topicId())
                    .param("endOffset", endOffset.endOffset())
                    .update();
        }
    }
}
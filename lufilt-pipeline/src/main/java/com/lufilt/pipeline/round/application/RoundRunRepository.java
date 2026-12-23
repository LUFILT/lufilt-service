package com.lufilt.pipeline.round.application;

import com.lufilt.pipeline.round.domain.PartitionEndOffset;
import com.lufilt.pipeline.round.domain.Round;
import com.lufilt.pipeline.round.domain.RoundStatus;

import java.time.Instant;
import java.util.List;

/** collection.round_run (JdbcClient) */
public interface RoundRunRepository {

    /** COLLECTING */
    boolean createIfAbsent(Round round);

    /** 마감 시각이 지났는데 COLLECTING인 회차. since보다 이른 회차는 뺌 */
    List<Round> findUnclosed(Instant since, Instant now);

    /**
     * COLLECTING일 때만 마감 상태로 변경후 detail에 남김
     *
     * @return 바꿨으면 true, 이미 마감했거나 시작하지 않은 회차면 false
     */
    boolean close(Instant roundAt, RoundStatus status, int runningJobs, int unpublishedPages, Instant closedAt);

    /** 마감 때 읽은 파티션별 끝 오프셋을 round_offset에 저장 */
    void saveEndOffsets(Instant roundAt, List<PartitionEndOffset> endOffsets);
}

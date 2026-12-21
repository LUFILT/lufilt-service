package com.lufilt.pipeline.collection.application;

import com.lufilt.pipeline.collection.domain.CollectionJob;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import com.lufilt.pipeline.collection.domain.RunStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** collection.collection_run (JdbcClient). 문장마다 바로 커밋(작업 실행은 트랜잭션 밖) */
public interface CollectionRunRepository {

    /** RUNNING으로 기록하고 DB가 만든 run_id(uuidv7)를 돌려준다 */
    UUID start(Instant roundAt, Platform platform, CollectionJob job, LocalDate quotaDay, Instant startedAt);

    /** 페이지 하나를 받을 때마다 건수, 페이지 수, 쿼터 비용을 더한다 */
    void addPage(UUID runId, int itemCount, int quotaCost);

    /** 새로운 카테고리  */
    void addQuotaCost(UUID runId, int quotaCost);

    int countRunning(Instant roundAt);

    /** RUNNING일 때만 바꾼다 */
    void finish(UUID runId, RunStatus status, ErrorClass errorClass, Instant finishedAt);

    /**
     * Pod가 죽어 RUNNING으로 남은 회차 작업(round_at 있음)을 FAILED(error_class 없음)로 바꾼다
     *
     * @return 바꾼 행 수
     */
    int failRoundRunsStartedBefore(Instant startedBefore, Instant finishedAt);
}

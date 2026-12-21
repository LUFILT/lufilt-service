package com.lufilt.pipeline.round.application;

import com.lufilt.pipeline.collection.domain.CollectionJob;
import com.lufilt.pipeline.collection.domain.Platform;

/**
 * 회차마다 주기적으로 도는 수집 작업(CHART, WEBSUB_DETAIL, VIDEO_STATS, IG_RECENT).
 * 하루 작업(round_at 없음)과 재생 확인은 이 포트가 아님.
 * 실패는 예외로 알린다: {@link com.lufilt.pipeline.collection.domain.exception.CollectionException}이면 그 error_class, 그 밖은 분류 없음.
 */
public interface RoundCollectionJob {

    Platform platform();

    CollectionJob job();

    /** 트랜잭션 밖에서 부름(외부 API 호출) */
    Result collect(JobContext context);

    /** 정상 종료. 일부만 수집했으면 PARTIAL */
    enum Result {
        SUCCEEDED, PARTIAL
    }
}

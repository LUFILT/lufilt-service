package com.lufilt.pipeline.collection.domain;

/** 수집 작업 종류(V1 ck_run_job). 설계: docs/design/arch-1.4-round-flow.md(수집 소스와 쿼터) */
public enum CollectionJob {

    CHART(true),
    VIDEO_STATS(true),
    WEBSUB_DETAIL(true),
    IG_RECENT(true),
    UPLOAD_RECONCILE(false),
    AVAILABILITY(false),
    CHANNEL(false),
    SEARCH(false),
    NAVER_TREND(false);

    private final boolean roundJob;

    CollectionJob(boolean roundJob) {
        this.roundJob = roundJob;
    }

    /** 회차마다 주기적으로 도는 작업(collection_run.round_at이 있음). 하루 작업과 재생 확인은 아님 */
    public boolean isRoundJob() {
        return roundJob;
    }
}

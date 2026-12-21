package com.lufilt.pipeline.round.domain;

/** round_run.status(V1 ck_round_status) */
public enum RoundStatus {
    COLLECTING, CLOSED, PARTIAL;

    /** 마감 때 실행 중 작업이나 발행이 안 끝난 페이지가 있으면 PARTIAL */
    public static RoundStatus closedWith(int runningJobs, int unpublishedPages) {
        if (runningJobs > 0 || unpublishedPages > 0) {
            return PARTIAL;
        }
        return CLOSED;
    }
}

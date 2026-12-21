package com.lufilt.pipeline.round.application;

import com.lufilt.pipeline.collection.application.CollectionRunRepository;
import com.lufilt.pipeline.round.domain.Round;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import java.time.LocalDate;
import java.util.UUID;

/**
 * 회차 작업 실행 문맥.
 * runId는 원본 페이지(raw_payload.run_id)가 참조하고, 페이지마다 {@link #addPage}로 건수, 쿼터 비용을 바로 기록한다
 * (작업이 중간에 죽어도 그때까지 쓴 쿼터가 남음).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class JobContext {

    private final UUID runId;
    private final Round round;
    private final LocalDate quotaDay;
    private final CollectionRunRepository collectionRuns;

    public UUID runId() {
        return runId;
    }

    public Round round() {
        return round;
    }

    public LocalDate quotaDay() {
        return quotaDay;
    }

    /**
     * @param itemCount 페이지의 항목 수
     * @param quotaCost 그 페이지에 쓴 쿼터(SEARCH는 호출 수, 나머지는 GENERAL 단위)
     */
    public void addPage(int itemCount, int quotaCost) {
        if (itemCount < 0 || quotaCost < 0) {
            throw new IllegalArgumentException("음수: itemCount=" + itemCount + ", quotaCost=" + quotaCost);
        }
        collectionRuns.addPage(runId, itemCount, quotaCost);
    }

    /**
     * 페이지 없이 쓴 쿼터
     * @param itemCount
     * @param quotaCost
     */
    public void addQuotaCost(int quotaCost) {
        if (quotaCost < 0) {
            throw new IllegalArgumentException("음수: quotaCost=" + quotaCost);
        }
        if (quotaCost == 0) {
            return;
        }
        collectionRuns.addQuotaCost(runId, quotaCost);
    }
}

package com.lufilt.pipeline.quota.application;

import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.domain.Platform;

import java.time.Instant;

/**
 *  collection.quota_budget
 */
public interface QuotaBudgetRepository {

    boolean reserve(Platform platform, QuotaType quotaType, Instant windowStart, int limit, int cost);

    /** 예약한 cost를 사용량으로 표시(응답을 받았거나 시간 초과로 끝난 호출) */
    void markUsed(Platform platform, QuotaType quotaType, Instant windowStart, int cost);

    /** 한도 초과 */
    void exhaust(Platform platform, QuotaType quotaType, Instant windowStart);
}

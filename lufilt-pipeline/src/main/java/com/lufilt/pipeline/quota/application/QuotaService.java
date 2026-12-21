package com.lufilt.pipeline.quota.application;

import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;

/**
 * 외부 API 호출 1번마다 쿼터를 예약하고, 호출이 어떻게 끝나든 사용으로 표시한다(V1 quota_budget 주석, arch-1.4).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotaService {

    private static final String BUDGET_EXHAUSTED = "budgetExhausted";

    private static final int COST_PER_CALL = 1;

    private final QuotaBudgetRepository quotaBudgetRepository;
    private final QuotaProperties properties;
    private final Clock clock;

    public <T> T execute(Platform platform, QuotaType type, String resource, Supplier<T> call) {
        Instant windowStart = platform.quotaWindowStart(clock.instant());
        int limit = properties.limitOf(platform, type);
        if (!quotaBudgetRepository.reserve(platform, type, windowStart, limit, COST_PER_CALL)) {
            throw new ExternalApiException(ErrorClass.QUOTA, platform, resource, 0 , BUDGET_EXHAUSTED, 0);
        }
        try {
            return call.get();
        } finally {
            markUsed(platform, type, windowStart);
        }
    }

    private void markUsed(Platform platform, QuotaType type, Instant windowStart) {
        try {
            quotaBudgetRepository.markUsed(platform, type, windowStart, COST_PER_CALL);
        } catch (DataAccessException e) {
            // 사용량 반영 실패 시 예약량을 유지해 쿼터 초과를 방지
            // 외부 API 호출 결과와 원본 예외를 보존하기 위해 로그만 기록
            log.error("쿼터 사용 표시 실패, 예약으로 남음 platform={} type={} windowStart={}",
                    platform, type, windowStart, e);
        }
    }

    /**
     * 한도 초과 시에는 호출을 시작한 시각을 표시
     * @param platform
     * @param type
     * @param calledAt
     */
    public void exhaust(Platform platform, QuotaType type, Instant calledAt) {
        Instant windowStart = platform.quotaWindowStart(calledAt);
        try {
            quotaBudgetRepository.exhaust(platform, type, windowStart);
            log.warn("제공사 한도 초과, 기간 예산을 소진으로 표시 platform={} type={} windowStart={}",
                    platform, type, windowStart);
        } catch (DataAccessException e) {
            log.error("쿼터 소진 표시 실패 platform={} type={} windowStart={}", platform, type, windowStart, e);
        }
    }

}

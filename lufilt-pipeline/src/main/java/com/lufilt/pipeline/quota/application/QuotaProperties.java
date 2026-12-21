package com.lufilt.pipeline.quota.application;

import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.domain.Platform;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Map;

/**
 * 플랫폼 & 쿼터 종류별 한도(quota_budget.quota_limit)
 */
@Validated
@ConfigurationProperties("lufilt.pipeline.quota")
public record QuotaProperties(@NotEmpty Map<Platform, Map<QuotaType, @Positive Integer>> limits) {

    public int limitOf(Platform platform, QuotaType quotaType) {
        Integer limit = limits.getOrDefault(platform, Map.of()).get(quotaType);
        if (limit == null) {
            throw new IllegalArgumentException("쿼터 한도 설정이 없음: lufilt.pipeline.quota.limits." + platform + "." + quotaType);
        }
        return limit;
    }
}

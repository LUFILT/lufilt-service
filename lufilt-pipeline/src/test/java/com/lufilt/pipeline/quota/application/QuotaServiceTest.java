package com.lufilt.pipeline.quota.application;

import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.domain.Platform;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class QuotaServiceTest {

    static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    final QuotaBudgetRepository budgets = mock(QuotaBudgetRepository.class);
    final QuotaProperties properties = new QuotaProperties(Map.of(Platform.YOUTUBE, Map.of(QuotaType.GENERAL, 10)));
    final QuotaService quota = new QuotaService(budgets, properties, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void 호출이_실패해도_사용으로_표시하고_원래_예외를_그대로_던진다() {
        when(budgets.reserve(any(), any(), any(), anyInt(), anyInt())).thenReturn(true);
        var timeout = new RuntimeException("read timed out");

        assertThatThrownBy(() -> quota.execute(Platform.YOUTUBE, QuotaType.GENERAL, "videos", () -> {
            throw timeout;
        })).isSameAs(timeout);

        verify(budgets).markUsed(Platform.YOUTUBE, QuotaType.GENERAL, Platform.YOUTUBE.quotaWindowStart(NOW), 1);
    }
}

package com.lufilt.pipeline.quota.infra;

import com.lufilt.db.MigratedPostgres;
import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.domain.Platform;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** quota_budget 저장소 통합 테스트(PG18, 서비스 로그인 계정 lufilt_pipeline) */
class JdbcQuotaBudgetRepositoryTest {

    static final JdbcClient JDBC = JdbcClient.create(MigratedPostgres.createLogin("lufilt_pipeline").dataSource());
    static final Instant WINDOW = Instant.parse("2026-12-21T08:00:00Z");

    final JdbcQuotaBudgetRepository budgets = new JdbcQuotaBudgetRepository(JDBC);

    @Test
    void 동시에_예약해도_한도까지만_성공한다() throws Exception {
        int threads = 8;
        int limit = 3;
        var ready = new CountDownLatch(threads);
        var go = new CountDownLatch(1);
        var results = new ArrayList<Future<Boolean>>();
        try (var pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return budgets.reserve(Platform.YOUTUBE, QuotaType.GENERAL, WINDOW, limit, 1);
                }));
            }
            ready.await();
            go.countDown();
            int reserved = 0;
            for (var result : results) {
                if (result.get()) {
                    reserved++;
                }
            }
            assertThat(reserved).isEqualTo(limit);
        }
    }
}
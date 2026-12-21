package com.lufilt.pipeline.quota.infra;

import com.lufilt.pipeline.quota.application.QuotaBudgetRepository;
import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.domain.Platform;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

@Repository
@RequiredArgsConstructor
public class JdbcQuotaBudgetRepository implements QuotaBudgetRepository {

    private final JdbcClient jdbc;


    @Override
    public boolean reserve(Platform platform, QuotaType type, Instant windowStart, int limit, int cost) {
        int rows = jdbc.sql("""
                        INSERT INTO collection.quota_budget AS b (platform, quota_type, window_start, quota_limit, reserved)
                                VALUES (:platform, :type, :windowStart, :limit, :cost)
                                ON CONFLICT (platform, quota_type, window_start) DO UPDATE
                                   SET reserved = b.reserved + EXCLUDED.reserved
                                 WHERE b.used + b.reserved + EXCLUDED.reserved <= b.quota_limit""")
                .param("platform", platform.name())
                .param("type", type.name())
                .param("windowStart", Timestamp.from(windowStart))
                .param("limit", limit)
                .param("cost", cost)
                .update();
        return rows == 1;
    }

    @Override
    public void markUsed(Platform platform, QuotaType type, Instant windowStart, int cost) {
        jdbc.sql("""
                        UPDATE collection.quota_budget
                           SET reserved = reserved - :cost, used = used + :cost
                         WHERE platform = :platform AND quota_type = :type AND window_start = :windowStart""")
                .param("cost", cost)
                .param("platform", platform.name())
                .param("type", type.name())
                .param("windowStart", Timestamp.from(windowStart))
                .update();
    }

    @Override
    public void exhaust(Platform platform, QuotaType type, Instant windowStart) {
        jdbc.sql("""
                        UPDATE collection.quota_budget
                        SET used = GREATEST(used, quota_limit)
                        WHERE platform = :platform AND quota_type = :type and window_start = :windowStart""")
                .param("platform", platform.name())
                .param("type", type.name())
                .param("windowStart", Timestamp.from(windowStart))
                .update();

    }
}

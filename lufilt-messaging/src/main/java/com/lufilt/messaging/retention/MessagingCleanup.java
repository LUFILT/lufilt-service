package com.lufilt.messaging.retention;

import com.lufilt.messaging.retention.repository.MessagingCleanupRepository;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.Objects;
import java.util.function.IntUnaryOperator;

/**
 * 보관 기한이 지난 발행 outbox와 소비 기록을 지운다(기한은 lufilt.messaging.retention).
 * 설계: docs/design/core-3.5-retention.md
 * n건씩 끊어 지우고, 지운 건수가 n보다 적으면 멈춘다. DB 작업은 {@link MessagingCleanupRepository}가 맡음.
 */
public class MessagingCleanup {

    private final MessagingCleanupRepository cleanups;
    private final Duration outboxAge;
    private final Duration processedAge;
    private final int batchSize;
    private static final Logger log = LoggerFactory.getLogger(MessagingCleanup.class);

    // 결과 건수
    public record Result(int outbox, int processed) {
    }
    /**
     * @param cleanups     서비스 스키마의 정리 저장소
     * @param outboxAge    발행된 outbox 보관 기한
     * @param processedAge 소비 기록 보관 기한
     * @param batchSize    한 번(한 문장)에 지우는 최대 건수
     */
    public MessagingCleanup(MessagingCleanupRepository cleanups, Duration outboxAge, Duration processedAge, int batchSize) {
        this.cleanups = Objects.requireNonNull(cleanups, "cleanups");
        this.outboxAge = Objects.requireNonNull(outboxAge, "outboxAge");
        this.processedAge = Objects.requireNonNull(processedAge, "processedAge");
        this.batchSize = requireBatchSize(batchSize);
    }

    private static int requireBatchSize(int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize는 1 이상: " + batchSize);
        }
        return batchSize;
    }

    /**
     * 서비스 스키마의 shedlock 표를 쓰는 잠금(시각은 DB 기준)
     * @param jdbcTemplate
     * @param schema
     * @return
     */
    public static LockProvider lockProvider(JdbcTemplate jdbcTemplate, String schema) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbcTemplate)
                .withTableName(schema + ".shedlock")
                .usingDbTime()
                .build());
    }

    /**
     * 1시간마다. 여러 Pod 중 하나만 실행하고, 끝나도 5분은 다시 잡지 않음
     */
    @Scheduled(cron = "${lufilt.messaging.retention.cron:0 0 * * * *}")
    @SchedulerLock(name = "messaging-cleanup", lockAtLeastFor = "PT5M", lockAtMostFor = "PT30M")
    public void scheduled() {
        Result result = run();
        log.info("메시징 기록 정리 schema={} outbox={} processed={}", cleanups.schema(), result.outbox(), result.processed());
    }

    public Result run() {
        int outbox = deleteInBatches(limit -> cleanups.deleteExpiredOutbox(outboxAge, limit));
        int processed = 0;
        for (String group : cleanups.consumerGroups()) {
            processed += deleteInBatches(limit -> cleanups.deleteExpiredProcessed(group, processedAge, limit));
        }
        return new Result(outbox, processed);
    }

    /**
     * 문장마다 자동 커밋(한 번에 n건까지만 잠금, WAL). 지운 건수가 n보다 적으면 멈춤
     * @param deleteBatch
     * @return
     */
    private int deleteInBatches(IntUnaryOperator deleteBatch) {
        int total = 0;
        while (true) {
            int deleted = deleteBatch.applyAsInt(batchSize);
            total += deleted;
            if (deleted < batchSize) {
                return total;
            }
        }
    }
}
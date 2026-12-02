package com.lufilt.common.retention;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.List;

/**
 * 보관 기한이 지난 발행 outbox(3일)와 소비 기록(7일)을 지운다. 설계: docs/design/core-3.5-retention.md
 * 생성 시각과 같은 값인 UUIDv7 키 범위로 지우고, PK로 n건씩 골라 끊어 지운다(지운 건수가 n보다 적으면 멈춤).
 * 발행하지 못한 outbox 행은 기한이 지나도 남긴다(복구 뒤 발행).
 * 서비스가 자기 스키마로 빈을 만들고 스케줄링과 ShedLock을 켠다.
 */
public class MessagingCleanup {

    private static final Logger log = LoggerFactory.getLogger(MessagingCleanup.class);

    /** 결과 건수 */
    public record Result(int outbox, int processed) {
    }

    private final JdbcClient jdbc;
    private final String schema;
    private final int batchSize;

    /**
     * @param schema    서비스 스키마(outbox_event·processed_event가 있는 곳). 코드 상수만 넘김
     * @param batchSize 한 번(한 트랜잭션)에 지우는 최대 건수
     */
    public MessagingCleanup(JdbcClient jdbc, String schema, int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize는 1 이상: " + batchSize);
        }
        this.jdbc = jdbc;
        this.schema = schema;
        this.batchSize = batchSize;
    }

    /**
     * 서비스 스키마의 shedlock 표를 쓰는 잠금. 시각은 DB 기준(Pod 시계 차이와 무관).
     * DB 세션이 UTC여야 함: ShedLock은 timezone('utc', now())(시간대 없는 값)을 넣어 timestamptz 컬럼에 세션 시간대로 들어감.
     * 서비스는 LufiltTime.useUtcAsDefault()로 세션을 UTC로 둠
     */
    public static LockProvider lockProvider(JdbcTemplate jdbcTemplate, String schema) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbcTemplate)
                .withTableName(schema + ".shedlock")
                .usingDbTime()
                .build());
    }

    /** 1시간마다. 여러 Pod 중 하나만 실행하고, 끝나도 5분은 다시 잡지 않음 */
    @Scheduled(cron = "${lufilt.retention.messaging.cron:0 0 * * * *}")
    @SchedulerLock(name = "messaging-cleanup", lockAtLeastFor = "PT5M", lockAtMostFor = "PT30M")
    public void scheduled() {
        var result = run();
        log.info("메시징 기록 정리 schema={} outbox={} processed={}", schema, result.outbox(), result.processed());
    }

    public Result run() {
        int outbox = deleteInBatches("""
                DELETE FROM %1$s.outbox_event WHERE event_id IN (
                  SELECT event_id FROM %1$s.outbox_event
                  WHERE published_at IS NOT NULL AND event_id < (SELECT uuidv7(interval '-3 days'))
                  ORDER BY event_id LIMIT :n)""".formatted(schema), null);

        int processed = 0;
        for (var group : consumerGroups()) {
            processed += deleteInBatches("""
                    DELETE FROM %1$s.processed_event WHERE (consumer_group, event_id) IN (
                      SELECT consumer_group, event_id FROM %1$s.processed_event
                      WHERE consumer_group = :g AND event_id < (SELECT uuidv7(interval '-7 days'))
                      ORDER BY event_id LIMIT :n)""".formatted(schema), group);
        }
        return new Result(outbox, processed);
    }

    private List<String> consumerGroups() {
        return jdbc.sql("SELECT DISTINCT consumer_group FROM " + schema + ".processed_event")
                .query(String.class).list();
    }

    /** 문장마다 자동 커밋(한 번에 n건까지만 잠금·WAL) */
    private int deleteInBatches(String sql, String consumerGroup) {
        int total = 0;
        while (true) {
            var statement = jdbc.sql(sql).param("n", batchSize);
            if (consumerGroup != null) {
                statement = statement.param("g", consumerGroup);
            }
            int deleted = statement.update();
            total += deleted;
            if (deleted < batchSize) {
                return total;
            }
        }
    }
}

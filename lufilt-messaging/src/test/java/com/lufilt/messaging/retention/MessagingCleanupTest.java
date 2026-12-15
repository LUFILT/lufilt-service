package com.lufilt.messaging.retention;

import com.lufilt.messaging.retention.repository.JdbcMessagingCleanupRepository;
import com.lufilt.db.MigratedPostgres;
import net.javacrumbs.shedlock.core.LockConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 기한 지난 outbox, 소비 기록 정리 통합 테스트(PG18, 서비스 로그인 계정 lufilt_api, account 스키마).
 * 설계: docs/design/core-3.5-retention.md
 */
class MessagingCleanupTest {

    static final String SCHEMA = "account";
    static final DataSource DATA_SOURCE = MigratedPostgres.createLogin("lufilt_api").dataSource();
    static final JdbcClient JDBC = JdbcClient.create(DATA_SOURCE);
    /** 기한 지난 행보다 작게 잡아 여러 번 끊어 지우는지 확인 */
    static final int BATCH = 2;
    static final Duration OUTBOX_AGE = Duration.ofDays(7);
    static final Duration PROCESSED_AGE = Duration.ofDays(14);

    final MessagingCleanup cleanup = new MessagingCleanup(new JdbcMessagingCleanupRepository(JDBC, SCHEMA),
            OUTBOX_AGE, PROCESSED_AGE, BATCH);

    @BeforeEach
    void clean() {
        JDBC.sql("DELETE FROM account.outbox_event").update();
        JDBC.sql("DELETE FROM account.processed_event").update();
    }

    @Test
    void 발행하고_7일_지난_outbox만_끊어서_모두_지운다() {
        var expired = List.of(outbox("-8 days", true), outbox("-8 days", true), outbox("-7 days -1 minute", true),
                outbox("-10 days", true), outbox("-9 days", true));   // BATCH의 2배 넘게: 3번 돌아야 다 지움
        var unpublished = outbox("-10 days", false);   // 복구 뒤 발행해야 하므로 남김
        var recent = outbox("-6 days -23 hours", true);
        var now = outbox("0 days", true);

        var result = cleanup.run();

        assertThat(result.outbox()).isEqualTo(expired.size());
        assertThat(outboxIds()).containsExactlyInAnyOrder(unpublished, recent, now);
    }

    @Test
    void 기한_지난_행이_BATCH의_배수여도_멈춘다() {
        outbox("-8 days", true);
        outbox("-8 days", true);
        outbox("-8 days", true);
        outbox("-8 days", true);

        assertThat(cleanup.run().outbox()).isEqualTo(4);
        assertThat(cleanup.run().outbox()).isZero();
    }

    @Test
    void 소비_기록은_컨슈머_그룹마다_14일_지난_것만_지운다() {
        processed("lufilt-api", "-15 days");
        processed("lufilt-api", "-15 days");
        processed("lufilt-api", "-14 days -1 minute");
        var apiRecent = processed("lufilt-api", "-13 days -23 hours");
        processed("old-group", "-30 days");
        processed("old-group", "-16 days");
        var oldGroupRecent = processed("old-group", "0 days");

        var result = cleanup.run();

        assertThat(result.processed()).isEqualTo(5);
        assertThat(JDBC.sql("SELECT event_id FROM account.processed_event").query(UUID.class).list())
                .containsExactlyInAnyOrder(apiRecent, oldGroupRecent);
    }

    @Test
    void 서비스_계정으로_서비스_스키마의_shedlock_잠금을_잡는다() {
        var provider = MessagingCleanup.lockProvider(new JdbcTemplate(DATA_SOURCE), SCHEMA);
        var name = "test-" + UUID.randomUUID();
        var config = new LockConfiguration(Instant.now(), name, Duration.ofMinutes(30), Duration.ofMinutes(5));

        var lock = provider.lock(config);

        assertThat(lock).isPresent();
        assertThat(provider.lock(config)).as("다른 Pod는 잡지 못함").isEmpty();
        lock.get().unlock();
        assertThat(provider.lock(config)).as("lockAtLeastFor(5분) 동안은 풀어도 다시 못 잡음").isEmpty();
        assertThat(JDBC.sql("SELECT lock_until BETWEEN now() + interval '4 minutes' AND now() + interval '6 minutes' FROM account.shedlock WHERE name = :n")
                .param("n", name).query(Boolean.class).single())
                .as("세션 시간대와 상관없이 잠금 시각이 실제 시각 기준(timestamptz)").isTrue();
    }

    /** @param age uuidv7 시각 이동(interval) */
    UUID outbox(String age, boolean published) {
        return JDBC.sql("""
                        INSERT INTO account.outbox_event (event_id, topic, message_key, payload, published_at)
                        VALUES (uuidv7(CAST(:age AS interval)), 't', 'k', '{}'::jsonb, CASE WHEN :published THEN now() END)
                        RETURNING event_id""")
                .param("age", age).param("published", published).query(UUID.class).single();
    }

    UUID processed(String group, String age) {
        return JDBC.sql("""
                        INSERT INTO account.processed_event (consumer_group, event_id)
                        VALUES (:g, uuidv7(CAST(:age AS interval))) RETURNING event_id""")
                .param("g", group).param("age", age).query(UUID.class).single();
    }

    List<UUID> outboxIds() {
        return JDBC.sql("SELECT event_id FROM account.outbox_event").query(UUID.class).list();
    }
}
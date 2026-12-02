package com.lufilt.collector.round.infra;

import com.lufilt.collector.round.domain.CollectionJob;
import com.lufilt.collector.round.domain.ErrorClass;
import com.lufilt.collector.round.domain.Platform;
import com.lufilt.collector.round.domain.Round;
import com.lufilt.collector.round.domain.RunStatus;
import com.lufilt.db.MigratedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** round_run·collection_run 저장소 통합 테스트(PG18, 서비스 로그인 계정 lufilt_collector) */
class JdbcRoundStoresTest {

    static final JdbcClient JDBC = JdbcClient.create(MigratedPostgres.createLogin("lufilt_collector").dataSource());
    static final Instant NOW = Instant.parse("2026-12-02T06:20:00Z");

    final JdbcRoundRunStore rounds = new JdbcRoundRunStore(JDBC);
    final JdbcCollectionRunStore runs = new JdbcCollectionRunStore(JDBC);

    @BeforeEach
    void clean() {
        JDBC.sql("DELETE FROM collection.collection_run").update();
        JDBC.sql("DELETE FROM collection.round_run").update();
    }

    @Test
    void 같은_회차를_동시에_시작해도_한_행이고_한_번만_새로_만든다() throws Exception {
        var round = Round.containing(NOW);
        int threads = 8;
        var ready = new CountDownLatch(threads);
        var go = new CountDownLatch(1);
        var results = new ArrayList<Future<Boolean>>();
        try (var pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return rounds.createIfAbsent(round);
                }));
            }
            ready.await();
            go.countDown();
            int created = 0;
            for (var r : results) {
                created += r.get() ? 1 : 0;
            }
            assertThat(created).isEqualTo(1);
        }

        var row = JDBC.sql("SELECT cutoff_at, status FROM collection.round_run").query().singleRow();
        assertThat(row).containsEntry("status", "COLLECTING");
        assertThat(((java.sql.Timestamp) row.get("cutoff_at")).toInstant()).isEqualTo(round.cutoffAt());
    }

    @Test
    void 실행_기록은_페이지마다_더하고_RUNNING일_때만_끝낸다() {
        var round = Round.containing(NOW);
        rounds.createIfAbsent(round);
        var runId = runs.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.CHART, LocalDate.parse("2026-12-01"), NOW);

        runs.addPage(runId, 50, 1);
        runs.addPage(runId, 30, 1);
        runs.finish(runId, RunStatus.FAILED, ErrorClass.QUOTA, NOW.plusSeconds(10));
        runs.finish(runId, RunStatus.SUCCEEDED, null, NOW.plusSeconds(20));   // 이미 끝남: 바뀌지 않음

        var row = run(runId);
        assertThat(row).containsEntry("status", "FAILED").containsEntry("error_class", "QUOTA")
                .containsEntry("page_count", 2).containsEntry("item_count", 80).containsEntry("quota_cost", 2)
                .containsEntry("platform", "YOUTUBE").containsEntry("job", "CHART");
        assertThat(row.get("quota_day")).hasToString("2026-12-01");
    }

    @Test
    void RUNNING으로_15분_넘게_남은_회차_작업만_FAILED로_바꾼다() {
        var round = Round.containing(NOW.minus(Duration.ofMinutes(30)));
        rounds.createIfAbsent(round);
        var day = LocalDate.parse("2026-12-01");
        var stale = runs.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.CHART, day, NOW.minus(Duration.ofMinutes(16)));
        var recent = runs.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.WEBSUB_DETAIL, day, NOW.minus(Duration.ofMinutes(14)));
        var daily = runs.start(null, Platform.YOUTUBE, CollectionJob.CHANNEL, day, NOW.minus(Duration.ofHours(2)));
        var done = runs.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.VIDEO_STATS, day, NOW.minus(Duration.ofMinutes(20)));
        runs.finish(done, RunStatus.SUCCEEDED, null, NOW.minus(Duration.ofMinutes(18)));

        int changed = runs.failRoundRunsStartedBefore(NOW.minus(Duration.ofMinutes(15)), NOW);

        assertThat(changed).isEqualTo(1);
        assertThat(run(stale)).containsEntry("status", "FAILED").containsEntry("error_class", null);
        assertThat(run(stale).get("finished_at")).isNotNull();
        assertThat(run(recent)).containsEntry("status", "RUNNING");
        assertThat(run(daily)).as("하루 작업(round_at 없음)은 대상 아님").containsEntry("status", "RUNNING");
        assertThat(run(done)).containsEntry("status", "SUCCEEDED");
    }

    Map<String, Object> run(UUID runId) {
        return JDBC.sql("SELECT * FROM collection.collection_run WHERE run_id = :id").param("id", runId).query().singleRow();
    }
}

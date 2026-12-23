package com.lufilt.pipeline.round.infra;

import com.lufilt.pipeline.collection.infra.JdbcCollectionRunRepository;
import com.lufilt.pipeline.collection.domain.CollectionJob;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import com.lufilt.pipeline.round.domain.Round;
import com.lufilt.pipeline.collection.domain.RunStatus;
import com.lufilt.db.MigratedPostgres;
import com.lufilt.pipeline.round.domain.RoundStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** round_run, collection_run 저장소 통합 테스트(PG18, 서비스 로그인 계정 lufilt_pipeline) */
class JdbcRunRepositoriesTest {

    static final JdbcClient JDBC = JdbcClient.create(MigratedPostgres.createLogin("lufilt_pipeline").dataSource());
    static final Instant NOW = Instant.parse("2026-12-02T06:20:00Z");

    final JdbcRoundRunRepository roundRuns = new JdbcRoundRunRepository(JDBC);
    final JdbcCollectionRunRepository collectionRuns = new JdbcCollectionRunRepository(JDBC);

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
                    return roundRuns.createIfAbsent(round);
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
        assertThat(((Timestamp) row.get("cutoff_at")).toInstant()).isEqualTo(round.cutoffAt());
    }

    @Test
    void 마감_시각이_지난_COLLECTING_회차만_오래된_순서로_찾는다() {
        var tooOld = new Round(Instant.parse("2026-12-02T05:15:00Z"));
        var closed = new Round(Instant.parse("2026-12-02T05:45:00Z"));
        var missed = new Round(Instant.parse("2026-12-02T06:00:00Z"));
        var current = new Round(Instant.parse("2026-12-02T06:15:00Z"));
        var notYet = new Round(Instant.parse("2026-12-02T06:30:00Z"));
        for (var round : List.of(current, tooOld, notYet, missed, closed)) {
            roundRuns.createIfAbsent(round);
        }
        roundRuns.close(closed.roundAt(), RoundStatus.CLOSED, 0, 0, NOW);

        var found = roundRuns.findUnclosed(NOW.minus(Duration.ofHours(1)), NOW);

        assertThat(found).containsExactly(missed, current);
    }

    @Test
    void 실행_기록은_DB가_만든_run_id를_돌려주고_페이지마다_더하고_RUNNING일_때만_끝낸다() {
        var round = Round.containing(NOW);
        roundRuns.createIfAbsent(round);
        var runId = collectionRuns.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.CHART, LocalDate.parse("2026-12-01"), NOW);

        collectionRuns.addPage(runId, 50, 1);
        collectionRuns.addPage(runId, 30, 1);
        collectionRuns.finish(runId, RunStatus.FAILED, ErrorClass.QUOTA, NOW.plusSeconds(10));
        collectionRuns.finish(runId, RunStatus.SUCCEEDED, null, NOW.plusSeconds(20));   // 이미 끝남: 바뀌지 않음

        assertThat(runId.version()).as("DB 기본값 uuidv7()").isEqualTo(7);
        var row = run(runId);
        assertThat(row).containsEntry("status", "FAILED").containsEntry("error_class", "QUOTA")
                .containsEntry("page_count", 2).containsEntry("item_count", 80).containsEntry("quota_cost", 2)
                .containsEntry("platform", "YOUTUBE").containsEntry("job", "CHART");
        assertThat(row.get("quota_day")).hasToString("2026-12-01");
    }

    @Test
    void RUNNING으로_15분_넘게_남은_회차_작업만_FAILED로_바꾼다() {
        var round = Round.containing(NOW.minus(Duration.ofMinutes(30)));
        roundRuns.createIfAbsent(round);
        var day = LocalDate.parse("2026-12-01");
        var stale = collectionRuns.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.CHART, day, NOW.minus(Duration.ofMinutes(16)));
        var recent = collectionRuns.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.WEBSUB_DETAIL, day, NOW.minus(Duration.ofMinutes(14)));
        var daily = collectionRuns.start(null, Platform.YOUTUBE, CollectionJob.CHANNEL, day, NOW.minus(Duration.ofHours(2)));
        var done = collectionRuns.start(round.roundAt(), Platform.YOUTUBE, CollectionJob.VIDEO_STATS, day, NOW.minus(Duration.ofMinutes(20)));
        collectionRuns.finish(done, RunStatus.SUCCEEDED, null, NOW.minus(Duration.ofMinutes(18)));

        int changed = collectionRuns.failRoundRunsStartedBefore(NOW.minus(Duration.ofMinutes(15)), NOW);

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

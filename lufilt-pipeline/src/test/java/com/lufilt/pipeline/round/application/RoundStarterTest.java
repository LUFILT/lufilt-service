package com.lufilt.pipeline.round.application;

import com.lufilt.pipeline.collection.application.CollectionRunRepository;
import com.lufilt.pipeline.collection.domain.exception.CollectionException;
import com.lufilt.pipeline.collection.domain.CollectionJob;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import com.lufilt.pipeline.round.domain.PartitionEndOffset;
import com.lufilt.pipeline.round.domain.Round;
import com.lufilt.pipeline.collection.domain.RunStatus;
import com.lufilt.pipeline.round.domain.RoundStatus;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** 스프링 없이 가짜 저장소, 작업으로 확인. 작업은 같은 스레드에서 바로 실행 */
class RoundStarterTest {

    static final RoundJobProperties PROPERTIES = new RoundJobProperties(Map.of(
            CollectionJob.CHART, Duration.ofMinutes(15),
            CollectionJob.WEBSUB_DETAIL, Duration.ofMinutes(15),
            CollectionJob.VIDEO_STATS, Duration.ofMinutes(30),
            CollectionJob.IG_RECENT, Duration.ofMinutes(30)));

    final FakeRoundRuns roundRuns = new FakeRoundRuns();
    final FakeCollectionRuns collectionRuns = new FakeCollectionRuns();

    @Test
    void 회차를_만들고_작업마다_실행_기록을_남긴다() {
        var chart = new FakeJob(Platform.YOUTUBE, CollectionJob.CHART, ctx -> {
            ctx.addPage(50, 1);
            ctx.addPage(50, 1);
            return RoundCollectionJob.Result.SUCCEEDED;
        });
        var at = Instant.parse("2026-12-02T06:00:30Z");   // KST 15:00:30

        assertThat(starter(at, chart).start()).isTrue();

        assertThat(roundRuns.created).containsExactly(Round.containing(at));
        var run = collectionRuns.only();
        assertThat(run.roundAt).isEqualTo(Instant.parse("2026-12-02T06:00:00Z"));
        assertThat(run.platform).isEqualTo(Platform.YOUTUBE);
        assertThat(run.quotaDay).as("YouTube는 태평양 시간 날짜").isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(run.status).isEqualTo(RunStatus.SUCCEEDED);
        assertThat(run.errorClass).isNull();
        assertThat(run.pages).isEqualTo(2);
        assertThat(run.items).isEqualTo(100);
        assertThat(run.cost).isEqualTo(2);
        assertThat(chart.contexts.getFirst().runId()).isEqualTo(run.runId);
    }

    @Test
    void 같은_회차를_다시_시작하면_작업을_다시_돌리지_않는다() {
        var chart = new FakeJob(Platform.YOUTUBE, CollectionJob.CHART, ctx -> RoundCollectionJob.Result.SUCCEEDED);
        var starter = starter(Instant.parse("2026-12-02T06:00:30Z"), chart);

        assertThat(starter.start()).isTrue();
        assertThat(starter.start()).isFalse();

        assertThat(chart.contexts).hasSize(1);
        assertThat(collectionRuns.runs).hasSize(1);
    }

    @Test
    void 주기_30분_작업은_00분과_30분_회차에만_돈다() {
        var chart = new FakeJob(Platform.YOUTUBE, CollectionJob.CHART, ctx -> RoundCollectionJob.Result.SUCCEEDED);
        var stats = new FakeJob(Platform.YOUTUBE, CollectionJob.VIDEO_STATS, ctx -> RoundCollectionJob.Result.SUCCEEDED);

        starter(Instant.parse("2026-12-02T06:15:10Z"), chart, stats).start();   // KST 15:15
        assertThat(chart.contexts).hasSize(1);
        assertThat(stats.contexts).isEmpty();

        starter(Instant.parse("2026-12-02T06:30:10Z"), chart, stats).start();   // KST 15:30
        assertThat(chart.contexts).hasSize(2);
        assertThat(stats.contexts).hasSize(1);
    }

    @Test
    void 결과와_예외에_따라_상태와_오류_분류를_기록한다() {
        var partial = new FakeJob(Platform.YOUTUBE, CollectionJob.CHART, ctx -> RoundCollectionJob.Result.PARTIAL);
        var quota = new FakeJob(Platform.YOUTUBE, CollectionJob.WEBSUB_DETAIL, ctx -> {
            ctx.addPage(10, 1);   // 실패 전까지 쓴 쿼터는 남음
            throw new CollectionException(ErrorClass.QUOTA, "quotaExceeded");
        });
        var unknown = new FakeJob(Platform.INSTAGRAM, CollectionJob.IG_RECENT, ctx -> {
            throw new IllegalStateException("예상 못 한 오류");
        });

        starter(Instant.parse("2026-12-02T06:00:30Z"), partial, quota, unknown).start();

        assertThat(collectionRuns.byJob(CollectionJob.CHART).status).isEqualTo(RunStatus.PARTIAL);
        var quotaRun = collectionRuns.byJob(CollectionJob.WEBSUB_DETAIL);
        assertThat(quotaRun.status).isEqualTo(RunStatus.FAILED);
        assertThat(quotaRun.errorClass).isEqualTo(ErrorClass.QUOTA);
        assertThat(quotaRun.cost).isEqualTo(1);
        var unknownRun = collectionRuns.byJob(CollectionJob.IG_RECENT);
        assertThat(unknownRun.status).isEqualTo(RunStatus.FAILED);
        assertThat(unknownRun.errorClass).isNull();
        assertThat(unknownRun.quotaDay).as("Instagram은 KST 날짜").isEqualTo(LocalDate.parse("2026-12-02"));
    }

    @Test
    void 시작할_때마다_15분_넘게_RUNNING인_회차_작업을_정리한다() {
        var at = Instant.parse("2026-12-02T06:00:30Z");

        starter(at).start();

        assertThat(collectionRuns.staleCutoffs).containsExactly(at.minus(Duration.ofMinutes(15)));
    }

    @Test
    void 회차_작업이_아닌_작업이_등록되면_DB를_건드리기_전에_멈춘다() {
        var daily = new FakeJob(Platform.YOUTUBE, CollectionJob.CHANNEL, ctx -> RoundCollectionJob.Result.SUCCEEDED);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> starter(Instant.parse("2026-12-02T06:00:30Z"), daily).start())
                .withMessageContaining("CHANNEL");

        assertThat(roundRuns.created).isEmpty();
        assertThat(collectionRuns.staleCutoffs).isEmpty();
        assertThat(daily.contexts).isEmpty();
    }

    RoundStarterService starter(Instant now, RoundCollectionJob... jobs) {
        return new RoundStarterService(roundRuns, collectionRuns, List.of(jobs), PROPERTIES, Runnable::run,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    static class FakeJob implements RoundCollectionJob {

        final Platform platform;
        final CollectionJob job;
        final Function<JobContext, Result> body;
        final List<JobContext> contexts = new ArrayList<>();

        FakeJob(Platform platform, CollectionJob job, Function<JobContext, Result> body) {
            this.platform = platform;
            this.job = job;
            this.body = body;
        }

        @Override
        public Platform platform() {
            return platform;
        }

        @Override
        public CollectionJob job() {
            return job;
        }

        @Override
        public Result collect(JobContext context) {
            contexts.add(context);
            return body.apply(context);
        }
    }

    static class FakeRoundRuns implements RoundRunRepository {

        final Set<Round> created = new HashSet<>();

        @Override
        public boolean createIfAbsent(Round round) {
            return created.add(round);
        }

        @Override
        public List<Round> findUnclosed(Instant since, Instant now) {
            throw new UnsupportedOperationException("회차 시작 테스트에서는 마감하지 않음");
        }

        @Override
        public boolean close(Instant roundAt, RoundStatus status, int runningJobs, int unpublishedPages, Instant closedAt) {
            throw new UnsupportedOperationException("회차 시작 테스트에서는 마감하지 않음");
        }

        @Override
        public void saveEndOffsets(Instant roundAt, List<PartitionEndOffset> endOffsets) {
            throw new UnsupportedOperationException("회차 시작 테스트에서는 마감하지 않음");
        }
    }

    static class Run {
        UUID runId;
        Instant roundAt;
        Platform platform;
        CollectionJob job;
        LocalDate quotaDay;
        RunStatus status = RunStatus.RUNNING;
        ErrorClass errorClass;
        int pages;
        int items;
        int cost;
    }

    static class FakeCollectionRuns implements CollectionRunRepository {

        final Map<UUID, Run> runs = new LinkedHashMap<>();
        final List<Instant> staleCutoffs = new ArrayList<>();

        @Override
        public UUID start(Instant roundAt, Platform platform, CollectionJob job, LocalDate quotaDay, Instant startedAt) {
            var run = new Run();
            run.runId = UUID.randomUUID();
            run.roundAt = roundAt;
            run.platform = platform;
            run.job = job;
            run.quotaDay = quotaDay;
            runs.put(run.runId, run);
            return run.runId;
        }

        @Override
        public void addPage(UUID runId, int itemCount, int quotaCost) {
            var run = runs.get(runId);
            run.pages++;
            run.items += itemCount;
            run.cost += quotaCost;
        }

        @Override
        public void addQuotaCost(UUID runId, int quotaCost) {

        }

        @Override
        public int countRunning(Instant roundAt) {
            return 0;
        }

        @Override
        public void finish(UUID runId, RunStatus status, ErrorClass errorClass, Instant finishedAt) {
            var run = runs.get(runId);
            run.status = status;
            run.errorClass = errorClass;
        }

        @Override
        public int failRoundRunsStartedBefore(Instant startedBefore, Instant finishedAt) {
            staleCutoffs.add(startedBefore);
            return 0;
        }

        Run only() {
            assertThat(runs).hasSize(1);
            return runs.values().iterator().next();
        }

        Run byJob(CollectionJob job) {
            return runs.values().stream().filter(r -> r.job == job).findFirst().orElseThrow();
        }
    }
}

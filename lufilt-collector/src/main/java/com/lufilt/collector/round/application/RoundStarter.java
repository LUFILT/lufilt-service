package com.lufilt.collector.round.application;

import com.lufilt.collector.round.domain.CollectionException;
import com.lufilt.collector.round.domain.CollectionJob;
import com.lufilt.collector.round.domain.ErrorClass;
import com.lufilt.collector.round.domain.Round;
import com.lufilt.collector.round.domain.RunStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * 회차 시작: round_run을 만들고 이 회차에 도는 작업마다 collection_run을 기록해 실행한다.
 * 같은 회차를 다시 시작하면 작업을 다시 돌리지 않는다(쿼터 이중 사용 방지).
 * 설계: docs/design/arch-1.4-round-flow.md
 */
public class RoundStarter {

    private static final Logger log = LoggerFactory.getLogger(RoundStarter.class);

    /** 이보다 오래 RUNNING인 회차 작업은 Pod가 죽은 것으로 봄 */
    static final Duration STALE_AFTER = Duration.ofMinutes(15);

    private final RoundRunStore rounds;
    private final CollectionRunStore runs;
    private final List<ScheduledJob> jobs;
    private final Executor executor;
    private final Clock clock;

    /** @param period 작업 주기(15분의 배수, 정각 기준) */
    record ScheduledJob(RoundCollectionJob job, Duration period) {

        ScheduledJob {
            if (!job.job().isRoundJob()) {
                throw new IllegalArgumentException("회차 작업이 아님: " + job.job());
            }
        }
    }

    /**
     * @param periods  작업 종류별 주기(15분의 배수). 등록한 작업의 주기가 없으면 시작하지 않음
     * @param executor 작업끼리 서로 막지 않게 따로 실행
     */
    public RoundStarter(RoundRunStore rounds, CollectionRunStore runs, List<? extends RoundCollectionJob> jobs,
                        Map<CollectionJob, Duration> periods, Executor executor, Clock clock) {
        this.rounds = rounds;
        this.runs = runs;
        this.jobs = jobs.stream().map(j -> {
            var period = periods.get(j.job());
            if (period == null) {
                throw new IllegalArgumentException("작업 주기 설정이 없음: " + j.job());
            }
            Round.containing(clock.instant()).isDue(period);   // 주기 형식 확인(15분의 배수)
            return new ScheduledJob(j, period);
        }).toList();
        this.executor = executor;
        this.clock = clock;
    }

    /**
     * 지금 시각이 속한 회차를 시작한다
     *
     * @return 새로 시작했으면 true, 이미 시작한 회차면 false
     */
    public boolean start() {
        var now = clock.instant();
        int stale = runs.failRoundRunsStartedBefore(now.minus(STALE_AFTER), now);
        if (stale > 0) {
            log.warn("RUNNING으로 남은 회차 작업 {}건을 FAILED로 바꿈(Pod 종료 추정)", stale);
        }

        var round = Round.containing(now);
        if (!rounds.createIfAbsent(round)) {
            log.info("이미 시작한 회차 roundAt={}", round.roundAt());
            return false;
        }
        for (var scheduled : jobs) {
            if (round.isDue(scheduled.period())) {
                launch(round, scheduled.job());
            }
        }
        return true;
    }

    private void launch(Round round, RoundCollectionJob job) {
        var startedAt = clock.instant();
        var quotaDay = job.platform().quotaDay(startedAt);
        var runId = runs.start(round.roundAt(), job.platform(), job.job(), quotaDay, startedAt);
        var context = new JobContext(runId, round, quotaDay, runs);
        executor.execute(() -> run(job, context));
    }

    private void run(RoundCollectionJob job, JobContext context) {
        RunStatus status;
        ErrorClass errorClass = null;
        try {
            status = switch (job.collect(context)) {
                case SUCCEEDED -> RunStatus.SUCCEEDED;
                case PARTIAL -> RunStatus.PARTIAL;
            };
        } catch (CollectionException e) {
            status = RunStatus.FAILED;
            errorClass = e.errorClass();
            log.warn("수집 실패 job={} runId={} errorClass={}", job.job(), context.runId(), errorClass, e);
        } catch (RuntimeException e) {
            status = RunStatus.FAILED;
            log.error("수집 실패(분류 없음) job={} runId={}", job.job(), context.runId(), e);
        }
        runs.finish(context.runId(), status, errorClass, clock.instant());
    }
}

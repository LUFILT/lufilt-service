package com.lufilt.collector.round.application;

import com.lufilt.collector.round.domain.CollectionException;
import com.lufilt.collector.round.domain.ErrorClass;
import com.lufilt.collector.round.domain.Round;
import com.lufilt.collector.round.domain.RunStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * 회차 시작: round_run을 만들고 이 회차에 도는 작업마다 collection_run을 기록해 실행한다.
 * 같은 회차를 다시 시작하면 작업을 다시 돌리지 않는다(쿼터 이중 사용 방지).
 * 설계: docs/design/arch-1.4-round-flow.md
 */
@Service
public class RoundStarter {

    private static final Logger log = LoggerFactory.getLogger(RoundStarter.class);

    /** 이보다 오래 RUNNING인 회차 작업은 Pod가 죽은 것으로 봄 */
    static final Duration STALE_AFTER = Duration.ofMinutes(15);

    private final RoundRunRepository roundRuns;
    private final CollectionRunRepository collectionRuns;
    private final List<RoundCollectionJob> jobs;
    private final RoundJobProperties properties;
    private final Executor executor;
    private final Clock clock;

    /** @param executor 작업끼리 서로 막지 않게 따로 실행(infra의 roundJobExecutor) */
    public RoundStarter(RoundRunRepository roundRuns, CollectionRunRepository collectionRuns,
                        List<RoundCollectionJob> jobs, RoundJobProperties properties,
                        @Qualifier("roundJobExecutor") Executor executor, Clock clock) {
        this.roundRuns = roundRuns;
        this.collectionRuns = collectionRuns;
        this.jobs = jobs;
        this.properties = properties;
        this.executor = executor;
        this.clock = clock;
    }

    /**
     * 지금 시각이 속한 회차를 시작한다
     *
     * @return 새로 시작했으면 true, 이미 시작한 회차면 false
     */
    public boolean start() {
        Instant now = clock.instant();
        Round round = Round.containing(now);
        List<RoundCollectionJob> dueJobs = dueJobs(round);   // 설정이 잘못됐으면 DB를 건드리기 전에 멈춤

        failStaleRuns(now);
        if (!roundRuns.createIfAbsent(round)) {
            log.info("이미 시작한 회차 roundAt={}", round.roundAt());
            return false;
        }
        for (RoundCollectionJob job : dueJobs) {
            launch(round, job);
        }
        return true;
    }

    private List<RoundCollectionJob> dueJobs(Round round) {
        return jobs.stream()
                .filter(job -> round.isDue(properties.periodOf(job.job())))
                .toList();
    }

    private void failStaleRuns(Instant now) {
        int stale = collectionRuns.failRoundRunsStartedBefore(now.minus(STALE_AFTER), now);
        if (stale > 0) {
            log.warn("RUNNING으로 남은 회차 작업 {}건을 FAILED로 바꿈(Pod 종료 추정)", stale);
        }
    }

    private void launch(Round round, RoundCollectionJob job) {
        Instant startedAt = clock.instant();
        LocalDate quotaDay = job.platform().quotaDay(startedAt);
        UUID runId = collectionRuns.start(round.roundAt(), job.platform(), job.job(), quotaDay, startedAt);
        JobContext context = new JobContext(runId, round, quotaDay, collectionRuns);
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
        collectionRuns.finish(context.runId(), status, errorClass, clock.instant());
    }
}

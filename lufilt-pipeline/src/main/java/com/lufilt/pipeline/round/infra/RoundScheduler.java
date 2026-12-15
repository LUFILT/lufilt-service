package com.lufilt.pipeline.round.infra;

import com.lufilt.pipeline.round.application.RoundStarter;
import com.lufilt.pipeline.common.time.LufiltTime;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * KST 00, 15, 30, 45분에 회차를 시작한다. 여러 Pod 중 하나만 실행(ShedLock).
 * 작업은 따로 실행되고 바로 돌아오므로 잠금은 짧다. 같은 회차를 두 번 시작해도 round_run이 한 행이라 작업은 한 번만 돈다.
 */
@Component
class RoundScheduler {

    private final RoundStarter starter;

    RoundScheduler(RoundStarter starter) {
        this.starter = starter;
    }

    @Scheduled(cron = "0 0/15 * * * *", zone = LufiltTime.BUSINESS_ZONE_ID)
    @SchedulerLock(name = "round-start", lockAtLeastFor = "PT1M", lockAtMostFor = "PT10M")
    public void startRound() {
        starter.start();
    }
}

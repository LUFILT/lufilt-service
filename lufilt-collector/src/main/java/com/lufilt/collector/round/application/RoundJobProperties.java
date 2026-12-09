package com.lufilt.collector.round.application;

import com.lufilt.collector.round.domain.CollectionJob;
import com.lufilt.collector.round.domain.Round;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 회차 작업 주기(15분의 배수). 배압 때 CHART를 30분으로 늘림(설계 1.6). 기본값은 application.yml
 *
 * @param periods 작업 종류별 주기. 회차 작업 4개가 모두 있어야 하고 회차 작업이 아닌 키는 안 됨(설정 오타를 시작할 때 잡음)
 */
@ConfigurationProperties("lufilt.collector.round")
public record RoundJobProperties(Map<CollectionJob, Duration> periods) {

    public RoundJobProperties {
        Map<CollectionJob, Duration> given = periods == null ? Map.of() : periods;
        requireRoundJobPeriods(given);
        periods = Map.copyOf(given);
    }

    /** 회차 작업이 아니면 IllegalArgumentException */
    public Duration periodOf(CollectionJob job) {
        Duration period = periods.get(job);
        if (period == null) {
            throw new IllegalArgumentException("회차 작업이 아님: " + job);
        }
        return period;
    }

    private static void requireRoundJobPeriods(Map<CollectionJob, Duration> given) {
        List<CollectionJob> missing = Stream.of(CollectionJob.values())
                .filter(CollectionJob::isRoundJob)
                .filter(job -> given.get(job) == null)
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("lufilt.collector.round.periods에 주기가 없음: " + missing);
        }
        for (Map.Entry<CollectionJob, Duration> entry : given.entrySet()) {
            if (!entry.getKey().isRoundJob()) {
                throw new IllegalArgumentException("lufilt.collector.round.periods에 회차 작업이 아닌 키: " + entry.getKey());
            }
            Round.requirePeriod(entry.getValue());
        }
    }
}

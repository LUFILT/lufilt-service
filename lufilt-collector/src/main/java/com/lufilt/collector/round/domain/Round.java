package com.lufilt.collector.round.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * 15분 회차. KST는 epoch 초를 900으로 내림(V1 ck_round_aligned)
 * 설계: docs/design/arch-1.4-round-flow.md
 *
 * @param roundAt 회차 시작
 */
public record Round(Instant roundAt) {

    public static final Duration LENGTH = Duration.ofMinutes(15);
    public static final Duration CUTOFF_DELAY = Duration.ofMinutes(5);

    public Round {
        if (!onFifteenMin(roundAt.getEpochSecond(), roundAt.getNano())){
            throw new IllegalArgumentException("15분 정각이 아님: " + roundAt);
        }
    }

    /**
     * 회차
     * @param instant
     * @return
     */
    public static Round containing (Instant instant) {
        long length = LENGTH.toSeconds();
        return new Round(Instant.ofEpochSecond(Math.floorDiv(instant.getEpochSecond(), length) * length));
    }

    /**
     * 정각 기준
     * 주기 작업이 이 회차에 도는지.
     * @param period
     * @return
     */
    public boolean isDue (Duration period) {
        requirePeriod(period);
        return roundAt.getEpochSecond() % period.getSeconds() == 0;
    }

    /**
     * 추가 작업 (15분의 배수)
     * @param period
     */
    public static void requirePeriod (Duration period) {
        if (period.isNegative() || period.isZero() || !onFifteenMin(period.getSeconds(), period.getNano())) {
            throw new IllegalArgumentException("주기는 15분의 배수: " + period);
        }
    }

    /**
     * 입력 마감(회차 + 5분).
     * 이 시각에 수집한 이벤트만 이 회차 입력.
     * @return
     */
    public Instant cutoffAt() {
        return roundAt.plus(CUTOFF_DELAY);
    }

    /**
     * 초기 15분 (초기 작업)
     * @param seconds
     * @param nanos
     * @return
     */
    private static boolean onFifteenMin(long seconds, long nanos) {
        return seconds % LENGTH.toSeconds() == 0 && nanos == 0;
    }

}

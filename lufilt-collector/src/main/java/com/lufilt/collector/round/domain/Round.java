package com.lufilt.collector.round.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * 15분 회차(KST 00·15·30·45분). KST는 UTC와 정시 단위로 차이 나므로 epoch 초를 900으로 내리면 된다(V1 ck_round_aligned와 같음).
 * 설계: docs/design/arch-1.4-round-flow.md
 *
 * @param roundAt  회차 시작
 * @param cutoffAt 입력 마감(roundAt + 5분). 이 시각 전에 수집한 이벤트만 이 회차 입력
 */
public record Round(Instant roundAt, Instant cutoffAt) {

    public static final Duration LENGTH = Duration.ofMinutes(15);
    public static final Duration CUTOFF_DELAY = Duration.ofMinutes(5);

    public Round {
        if (roundAt.getEpochSecond() % LENGTH.toSeconds() != 0 || roundAt.getNano() != 0) {
            throw new IllegalArgumentException("15분 정각이 아님: " + roundAt);
        }
        if (!cutoffAt.equals(roundAt.plus(CUTOFF_DELAY))) {
            throw new IllegalArgumentException("마감은 회차 + 5분: " + roundAt + ", " + cutoffAt);
        }
    }

    /** 시각이 속한 회차 */
    public static Round containing(Instant instant) {
        long length = LENGTH.toSeconds();
        var roundAt = Instant.ofEpochSecond(Math.floorDiv(instant.getEpochSecond(), length) * length);
        return new Round(roundAt, roundAt.plus(CUTOFF_DELAY));
    }

    /**
     * 주기 작업이 이 회차에 도는지. 주기는 15분의 배수이고 정각 기준(30분이면 00·30분 회차)
     */
    public boolean isDue(Duration period) {
        long seconds = period.toSeconds();
        if (seconds <= 0 || seconds % LENGTH.toSeconds() != 0 || period.toNanosPart() != 0) {
            throw new IllegalArgumentException("주기는 15분의 배수: " + period);
        }
        return roundAt.getEpochSecond() % seconds == 0;
    }
}

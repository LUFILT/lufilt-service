package com.lufilt.messaging.outbox;

import java.time.Duration;
import java.util.Objects;

/**
 * @param batchSize       한 번에 선점할 행 수
 * @param pollInterval    알림이 없을 때 확인 주기
 * @param shutdownTimeout 종료 때 ACK를 기다리는 최대 시간(graceful shutdown 제한 안)
 */
public record OutboxPublisherSettings(int batchSize, Duration pollInterval, Duration shutdownTimeout) {
    public static final OutboxPublisherSettings DEFAULT =
            new OutboxPublisherSettings(100, Duration.ofSeconds(10), Duration.ofSeconds(45));

    public OutboxPublisherSettings {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize는 1 이상");
        }
        Objects.requireNonNull(pollInterval, "pollInterval");
        Objects.requireNonNull(shutdownTimeout, "shutdownTimeout");
    }
}

package com.lufilt.common.consume;

import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.retrytopic.RetryTopicConfiguration;
import org.springframework.kafka.retrytopic.RetryTopicConfigurationBuilder;
import tools.jackson.core.JacksonException;

import java.time.Duration;

/**
 * 레코드 리스너의 재시도 토픽 설정. 설계: docs/design/arch-1.5-kafka.md
 * 처음 1번 + 재시도 2번(기본 1분, 10분 뒤) 뒤에도 실패하면 DLT로 보낸다.
 * 봉투를 읽지 못한 메시지(JSON 오류)는 다시 해도 같으므로 재시도 없이 바로 DLT로 보낸다.
 */
public final class RetryTopics {

    /** 처음 시도 + 재시도 2번 */
    public static final int MAX_ATTEMPTS = 3;
    public static final Duration DEFAULT_FIRST_DELAY = Duration.ofMinutes(1);
    /** 1분 → 10분 */
    public static final double MULTIPLIER = 10;

    private RetryTopics() {
    }

    /**
     * @param template   재시도·DLT 토픽으로 보낼 KafkaTemplate
     * @param firstDelay 첫 재시도까지 대기. 두 번째는 10배
     */
    public static RetryTopicConfiguration configuration(KafkaOperations<?, ?> template, Duration firstDelay) {
        long first = firstDelay.toMillis();
        return RetryTopicConfigurationBuilder.newInstance()
                .maxAttempts(MAX_ATTEMPTS)
                .exponentialBackoff(first, MULTIPLIER, (long) (first * MULTIPLIER))
                .notRetryOn(JacksonException.class)
                .create(template);
    }
}

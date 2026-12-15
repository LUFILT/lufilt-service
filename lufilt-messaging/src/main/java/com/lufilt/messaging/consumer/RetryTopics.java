package com.lufilt.messaging.consumer;

import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.retrytopic.RetryTopicConfiguration;
import org.springframework.kafka.retrytopic.RetryTopicConfigurationBuilder;
import tools.jackson.core.JacksonException;

import java.time.Duration;

/**
 * 레코드 리스너의 재시도 토픽 설정. 설계: docs/design/arch-1.5-kafka.md
 * 처음 1번 + 재시도 2번(기본 1분, 10분 뒤) 뒤에도 실패하면 DLT로 보낸다.
 * 봉투를 읽지 못한 메시지(JSON 오류)는 다시 해도 같으므로 재시도 없이 바로 DLT로 보낸다.
 * 재시도, DLT 토픽(리스너가 구독하는 원래 토픽도)은 파티션 {@value #PARTITIONS}개로 만든다.
 * 레코드 리스너 토픽은 모두 1개라 재시도 토픽은 원래 토픽과 같고 DLT는 그 이상이 된다.
 */
public final class RetryTopics {

    /** 처음 시도 + 재시도 2번 */
    public static final int MAX_ATTEMPTS = 3;
    public static final Duration DEFAULT_FIRST_DELAY = Duration.ofMinutes(1);
    /** 1분 → 10분 */
    public static final double MULTIPLIER = 10;
    /** 레코드 리스너 토픽의 파티션 수({@link com.lufilt.messaging.event.KafkaTopics} 참고). 6개 토픽에 레코드 리스너를 붙이면 토픽별로 바꿈(#28) */
    public static final int PARTITIONS = 1;
    /** 브로커 기본 복제 수를 씀 */
    private static final short BROKER_DEFAULT_REPLICATION = -1;

    private RetryTopics() {
    }

    /**
     * @param template   재시도, DLT 토픽으로 보낼 KafkaTemplate
     * @param firstDelay 첫 재시도까지 대기. 두 번째는 10배
     */
    public static RetryTopicConfiguration configuration(KafkaOperations<?, ?> template, Duration firstDelay) {
        long first = firstDelay.toMillis();
        return RetryTopicConfigurationBuilder.newInstance()
                .maxAttempts(MAX_ATTEMPTS)
                .exponentialBackoff(first, MULTIPLIER, (long) (first * MULTIPLIER))
                .notRetryOn(JacksonException.class)
                .autoCreateTopicsWith(PARTITIONS, BROKER_DEFAULT_REPLICATION)
                .create(template);
    }
}

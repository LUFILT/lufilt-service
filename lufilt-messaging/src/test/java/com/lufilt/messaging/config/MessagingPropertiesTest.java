package com.lufilt.messaging.config;

import com.lufilt.messaging.event.KafkaTopics;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

class MessagingPropertiesTest {
    @Test
    void 소비_기록_기한이_토픽_기한보다_길면_통과() {
        assertThatNoException().isThrownBy(() ->
                new MessagingProperties.Retention(5000, Duration.ofDays(7), KafkaTopics.RETENTION.plusDays(1)));
    }

    @Test
    void 소비_기록_기한이_토픽_기한_이하면_거부() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new MessagingProperties.Retention(5000, Duration.ofDays(7), KafkaTopics.RETENTION));
    }
}

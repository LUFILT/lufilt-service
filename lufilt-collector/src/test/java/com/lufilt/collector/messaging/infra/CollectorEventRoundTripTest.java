package com.lufilt.collector.messaging.infra;

import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.testing.EventRoundTripTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** lufilt-collector 이벤트 왕복(본문은 EventRoundTripTest) */
@SpringBootTest
class CollectorEventRoundTripTest extends EventRoundTripTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registerProperties(registry, "lufilt_collector");
    }

    CollectorEventRoundTripTest() {
        super("collection", "lufilt-collector", KafkaTopics.ITEM_COLLECTED, KafkaTopics.VIDEO_STATS_POLLED, KafkaTopics.ROUND_CLOSED, KafkaTopics.COMMAND_APPLIED);
    }
}

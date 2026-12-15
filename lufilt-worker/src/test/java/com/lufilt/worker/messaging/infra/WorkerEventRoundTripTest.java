package com.lufilt.worker.messaging.infra;

import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.testing.EventRoundTripTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** lufilt-worker 이벤트 왕복(본문은 EventRoundTripTest) */
@SpringBootTest
class WorkerEventRoundTripTest extends EventRoundTripTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registerProperties(registry, "lufilt_worker");
    }

    WorkerEventRoundTripTest() {
        super("analysis", "lufilt-worker", KafkaTopics.ROUND_ANALYZED, KafkaTopics.TOPIC_MERGED, KafkaTopics.COMMAND_APPLIED);
    }
}

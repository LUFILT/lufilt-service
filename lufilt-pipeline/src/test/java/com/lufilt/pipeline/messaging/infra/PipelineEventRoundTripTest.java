package com.lufilt.pipeline.messaging.infra;

import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.testing.EventRoundTripTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** lufilt-pipeline 이벤트 왕복(본문은 EventRoundTripTest) */
@SpringBootTest
class PipelineEventRoundTripTest extends EventRoundTripTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registerProperties(registry, "lufilt_pipeline");
    }

    PipelineEventRoundTripTest() {
        super("analysis", "lufilt-pipeline",
                KafkaTopics.ITEM_COLLECTED, KafkaTopics.VIDEO_STATS_POLLED, KafkaTopics.ROUND_CLOSED,
                KafkaTopics.ROUND_ANALYZED, KafkaTopics.TOPIC_MERGED, KafkaTopics.COMMAND_APPLIED);
    }
}

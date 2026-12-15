package com.lufilt.pipeline.messaging.infra;

import com.lufilt.messaging.testing.EventRoundTripTest;
import com.lufilt.pipeline.messaging.application.PipelineTopics;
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
                PipelineTopics.ITEM_COLLECTED, PipelineTopics.VIDEO_STATS_POLLED, PipelineTopics.ROUND_CLOSED,
                PipelineTopics.ROUND_ANALYZED, PipelineTopics.TOPIC_MERGED, PipelineTopics.COMMAND_APPLIED);
    }
}

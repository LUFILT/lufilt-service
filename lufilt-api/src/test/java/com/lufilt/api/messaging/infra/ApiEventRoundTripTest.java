package com.lufilt.api.messaging.infra;

import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.testing.EventRoundTripTest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** lufilt-api 이벤트 왕복(본문은 EventRoundTripTest) */
@SpringBootTest
class ApiEventRoundTripTest extends EventRoundTripTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registerProperties(registry, "lufilt_api");
    }

    ApiEventRoundTripTest() {
        super("account", "lufilt-api", KafkaTopics.USAGE_RECORDED, KafkaTopics.COMMAND_ISSUED, KafkaTopics.PLAYBACK_REPORTED);
    }
}

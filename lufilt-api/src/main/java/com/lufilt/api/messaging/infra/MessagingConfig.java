package com.lufilt.api.messaging.infra;

import com.lufilt.api.messaging.application.ApiTopics;
import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.config.LufiltMessagingConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaAdmin;

/** 공통 메시징 빈을 불러오고 토픽을 만듦 */

@Configuration(proxyBeanMethods = false)
@Import(LufiltMessagingConfiguration.class)
class MessagingConfig {

    /** 이 서비스가 발행하는 토픽. 브로커 자동 생성을 끄고 여기서 생성 */
    @Bean
    KafkaAdmin.NewTopics publishedTopics() {
        return KafkaTopics.newTopics(ApiTopics.USAGE_RECORDED, ApiTopics.COMMAND_ISSUED, ApiTopics.PLAYBACK_REPORTED);
    }
}
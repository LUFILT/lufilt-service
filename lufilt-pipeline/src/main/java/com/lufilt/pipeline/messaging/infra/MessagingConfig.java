package com.lufilt.pipeline.messaging.infra;

import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.config.LufiltMessagingConfiguration;
import com.lufilt.pipeline.messaging.application.PipelineTopics;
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
        return KafkaTopics.newTopics(
                PipelineTopics.ITEM_COLLECTED, PipelineTopics.VIDEO_STATS_POLLED, PipelineTopics.ROUND_CLOSED,
                PipelineTopics.ROUND_ANALYZED, PipelineTopics.TOPIC_MERGED, PipelineTopics.COMMAND_APPLIED);
    }
}
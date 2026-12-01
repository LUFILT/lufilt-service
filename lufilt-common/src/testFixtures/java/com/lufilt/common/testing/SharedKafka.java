package com.lufilt.common.testing;

import org.testcontainers.kafka.KafkaContainer;

/**
 * 테스트용 Kafka 브로커. 테스트 실행(JVM)마다 한 번 띄우고 테스트 클래스끼리 같이 쓴다(종료는 Testcontainers가 함).
 * 운영과 같이 브로커 1대(KRaft). 이미지 버전은 Spring Boot BOM의 Kafka 클라이언트(4.4.0)와 맞춤.
 */
public final class SharedKafka {

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        KAFKA.start();
    }

    private SharedKafka() {
    }

    public static String bootstrapServers() {
        return KAFKA.getBootstrapServers();
    }
}

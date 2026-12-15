package com.lufilt.messaging.testing;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.testcontainers.kafka.KafkaContainer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

/**
 * 테스트용 Kafka 브로커. 테스트 실행(JVM)마다 한 번 띄우고 테스트 클래스끼리 같이 쓴다(종료는 Testcontainers가 함).
 * 운영과 같이 브로커 1대(KRaft), 토픽 자동 생성은 끔(서비스가 NewTopic으로 만들어야 뜸).
 * 이미지 버전은 Spring Boot BOM의 Kafka 클라이언트(4.4.0)와 맞춤.
 */
public final class SharedKafka {

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0")
            .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    static {
        KAFKA.start();
    }

    private SharedKafka() {
    }

    public static String bootstrapServers() {
        return KAFKA.getBootstrapServers();
    }

    /** 스프링 없이 브로커를 쓰는 테스트용. 자동 생성을 껐으므로 보내기 전에 토픽을 만든다 */
    public static void createTopic(String name, int partitions) {
        try (var admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(name, Optional.of(partitions), Optional.empty()))).all().get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("토픽 생성 실패: " + name, e.getCause());
        }
    }
}

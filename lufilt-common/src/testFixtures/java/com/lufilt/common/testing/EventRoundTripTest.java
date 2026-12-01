package com.lufilt.common.testing;

import com.lufilt.common.consume.ProcessedEventHandler;
import com.lufilt.common.outbox.OutboxWriter;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * 서비스 이벤트 왕복 테스트(서비스 하나 안에서 outbox 저장 → 발행 → 소비).
 * 서비스 application.yml 설정(프로듀서 acks=all·멱등, 컨슈머, 재시도 토픽)을 그대로 쓴다.
 * 서비스마다 스키마·로그인 역할·컨슈머 그룹만 넘기는 하위 클래스를 둔다:
 * <pre>{@code
 * @SpringBootTest
 * class WorkerEventRoundTripTest extends EventRoundTripTest {
 *     @DynamicPropertySource
 *     static void properties(DynamicPropertyRegistry registry) { registerProperties(registry, "lufilt_worker"); }
 *     WorkerEventRoundTripTest() { super("analysis", "lufilt-worker"); }
 * }
 * }</pre>
 * 설계: docs/design/arch-1.5-kafka.md
 */
@Import(RoundTripListener.class)
public abstract class EventRoundTripTest {

    static final Duration WAIT = Duration.ofSeconds(30);

    private final String schema;
    private final String consumerGroup;

    @Autowired
    OutboxWriter writer;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    RoundTripListener listener;

    @Autowired
    ProcessedEventHandler handler;

    /**
     * @param schema        서비스 스키마(outbox_event·processed_event)
     * @param consumerGroup 서비스 컨슈머 그룹(spring.kafka.consumer.group-id)
     */
    protected EventRoundTripTest(String schema, String consumerGroup) {
        this.schema = schema;
        this.consumerGroup = consumerGroup;
    }

    /** 하위 클래스의 @DynamicPropertySource에서 부름. 재시도 간격만 짧게 줄임(200ms → 2초) */
    protected static void registerProperties(DynamicPropertyRegistry registry, String role) {
        ServiceTestProperties.register(registry, role);
        registry.add("lufilt.kafka.retry.first-delay", () -> "200ms");
    }

    @Test
    void 발행은_한_번_소비도_한_번() {
        var eventId = append(0);

        await().atMost(WAIT).untilAsserted(() -> assertThat(listener.processed(eventId)).isEqualTo(1));
        assertThat(handler.consumerGroup()).isEqualTo(consumerGroup);
        assertThat(publishedAt(eventId)).as("ACK 뒤 published_at 기록").isNotNull();
        assertThat(processedEvents(eventId)).isEqualTo(1);
        assertThat(listener.deliveries(eventId)).isEqualTo(1);
    }

    @Test
    void 같은_이벤트를_다시_보내면_건너뛴다() {
        var eventId = append(0);
        await().atMost(WAIT).untilAsserted(() -> assertThat(listener.processed(eventId)).isEqualTo(1));

        // outbox 행을 미발행으로 돌려 다시 발행(복구 때의 재발행과 같음)
        jdbc.sql("UPDATE " + schema + ".outbox_event SET published_at = NULL WHERE event_id = :id").param("id", eventId).update();
        jdbc.sql("SELECT pg_notify(:channel, '')").param("channel", "outbox_" + schema).query().listOfRows();

        await().atMost(WAIT).untilAsserted(() -> assertThat(listener.deliveries(eventId)).isEqualTo(2));
        assertThat(listener.processed(eventId)).isEqualTo(1);
        assertThat(processedEvents(eventId)).isEqualTo(1);
        assertThat(publishedAt(eventId)).isNotNull();
    }

    @Test
    void 처리가_실패하면_재시도_토픽에서_다시_처리한다() {
        var eventId = append(1);

        await().atMost(WAIT).untilAsserted(() -> assertThat(listener.processed(eventId)).isEqualTo(1));
        assertThat(listener.deliveries(eventId)).isEqualTo(2);
        assertThat(processedEvents(eventId)).isEqualTo(1);
    }

    @Test
    void 재시도까지_실패하면_DLT로_보내고_처리_기록은_남기지_않는다() {
        var eventId = append(99);

        await().atMost(WAIT).untilAsserted(() -> assertThat(dltContains(eventId)).isTrue());
        assertThat(listener.deliveries(eventId)).isEqualTo(3);   // 처음 1번 + 재시도 2번
        assertThat(listener.processed(eventId)).isZero();
        assertThat(processedEvents(eventId)).isZero();
    }

    UUID append(int failTimes) {
        return tx.execute(s -> writer.append(RoundTripListener.TOPIC, "key-" + UUID.randomUUID(), RoundTripListener.TYPE,
                Instant.now(), new RoundTripListener.Data(failTimes)));
    }

    Object publishedAt(UUID eventId) {
        return jdbc.sql("SELECT published_at FROM " + schema + ".outbox_event WHERE event_id = :id")
                .param("id", eventId).query().singleValue();
    }

    long processedEvents(UUID eventId) {
        return jdbc.sql("SELECT count(*) FROM " + schema + ".processed_event WHERE consumer_group = :g AND event_id = :id")
                .param("g", consumerGroup).param("id", eventId).query(Long.class).single();
    }

    boolean dltContains(UUID eventId) {
        var props = Map.<String, Object>of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, SharedKafka.bootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlt-check-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (var consumer = new KafkaConsumer<String, String>(props)) {
            consumer.subscribe(List.of(RoundTripListener.TOPIC + "-dlt"));
            for (int i = 0; i < 5; i++) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (json.readTree(record.value()).get("eventId").asString().equals(eventId.toString())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}

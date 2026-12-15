package com.lufilt.messaging.testing;

import com.lufilt.messaging.consumer.ProcessedEventHandler;
import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.messaging.outbox.OutboxWriter;
import com.lufilt.messaging.retention.MessagingCleanup;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.config.ConfigResource;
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
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * 서비스 이벤트 왕복 테스트(서비스 하나 안에서 outbox 저장 → 발행 → 소비).
 * 서비스 application.yml 설정(프로듀서 acks=all, 멱등, 컨슈머, 재시도 토픽)을 그대로 쓴다.
 * 브로커는 토픽 자동 생성을 끈 상태라 서비스가 만든 토픽만 있다.
 * 서비스마다 스키마, 로그인 역할, 컨슈머 그룹, 발행 토픽만 넘기는 하위 클래스를 둔다:
 * <pre>{@code
 * @SpringBootTest
 * class PipelineEventRoundTripTest extends EventRoundTripTest {
 *     @DynamicPropertySource
 *     static void properties(DynamicPropertyRegistry registry) { registerProperties(registry, "lufilt_pipeline"); }
 *     PipelineEventRoundTripTest() { super("analysis", "lufilt-pipeline", ROUND_ANALYZED, TOPIC_MERGED, COMMAND_APPLIED); }
 * }
 * }</pre>
 * 설계: docs/design/arch-1.5-kafka.md
 */
@Import(RoundTripListener.class)
public abstract class EventRoundTripTest {

    static final Duration WAIT = Duration.ofSeconds(30);

    private final String schema;
    private final String consumerGroup;
    private final List<KafkaTopics.Topic> publishedTopics;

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

    @Autowired
    MessagingCleanup cleanup;

    /**
     * @param schema        서비스 스키마(outbox_event, processed_event)
     * @param consumerGroup 서비스 컨슈머 그룹(spring.kafka.consumer.group-id)
     * @param publishedTopics 서비스가 발행하는 토픽(설계 arch-1.5 표)
     */
    protected EventRoundTripTest(String schema, String consumerGroup, KafkaTopics.Topic... publishedTopics) {
        this.schema = schema;
        this.consumerGroup = consumerGroup;
        this.publishedTopics = List.of(publishedTopics);
    }

    /** 하위 클래스의 @DynamicPropertySource에서 부름. 재시도 간격만 짧게 줄임(200ms → 2초) */
    protected static void registerProperties(DynamicPropertyRegistry registry, String role) {
        ServiceTestProperties.register(registry, role);
        registry.add("lufilt.messaging.retry.first-delay", () -> "200ms");
    }

    @Test
    void 자동_생성을_끈_브로커에_서비스가_토픽을_설계_파티션_수로_만든다() throws Exception {
        try (var admin = admin()) {
            var broker = admin.describeCluster().nodes().get().iterator().next().idString();
            var resource = new ConfigResource(ConfigResource.Type.BROKER, broker);
            var autoCreate = admin.describeConfigs(List.of(resource)).all().get().get(resource).get("auto.create.topics.enable");
            assertThat(autoCreate.value()).isEqualTo("false");

            var expected = publishedTopics.stream()
                    .collect(Collectors.toMap(KafkaTopics.Topic::name, KafkaTopics.Topic::partitions));
            assertThat(partitions(admin, expected.keySet())).isEqualTo(expected);

            // 재시도 2개 + DLT(@RetryableTopic이 만듦). 원래 토픽과 같은 파티션 수
            var names = admin.listTopics().names().get();
            var retryAndDlt = names.stream().filter(n -> n.startsWith(RoundTripListener.TOPIC + "-")).collect(Collectors.toSet());
            assertThat(retryAndDlt).hasSize(3).contains(RoundTripListener.TOPIC + "-dlt");
            assertThat(partitions(admin, retryAndDlt).values()).containsOnly(1);
        }
    }

    @Test
    void DB_세션_시간대는_UTC() {
        assertThat(jdbc.sql("SHOW TimeZone").query(String.class).single()).isEqualTo("UTC");
    }

    @Test
    void 정리_작업은_서비스_스키마의_shedlock으로_한_번만_돈다() {
        cleanup.scheduled();
        cleanup.scheduled();   // lockAtLeastFor(5분) 안이라 건너뜀

        var lockUntil = jdbc.sql("SELECT lock_until > now() + interval '4 minutes' FROM " + schema + ".shedlock WHERE name = 'messaging-cleanup'")
                .query(Boolean.class).single();
        assertThat(lockUntil).as("잠금이 서비스 스키마에 lockAtLeastFor만큼 남음").isTrue();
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

    static Admin admin() {
        return Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, SharedKafka.bootstrapServers()));
    }

    static Map<String, Integer> partitions(Admin admin, Set<String> topics) throws Exception {
        return admin.describeTopics(topics).allTopicNames().get().values().stream()
                .collect(Collectors.toMap(TopicDescription::name, d -> d.partitions().size()));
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

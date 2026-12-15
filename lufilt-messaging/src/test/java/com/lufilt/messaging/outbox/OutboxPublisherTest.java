package com.lufilt.messaging.outbox;

import com.lufilt.messaging.outbox.repository.JdbcOutboxRepository;
import com.lufilt.messaging.outbox.repository.OutboxRepository;
import com.lufilt.messaging.pg.PgNotificationListener;
import com.lufilt.messaging.testing.SharedKafka;
import com.lufilt.db.MigratedPostgres;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.awaitility.Awaitility.await;

/**
 * outbox 쓰기와 발행기 통합 테스트(PG18, Kafka 컨테이너, 서비스 로그인 계정 lufilt_api, account 스키마).
 * 설계: docs/design/arch-1.5-kafka.md
 */
class OutboxPublisherTest {

    static final String SCHEMA = "account";
    static final MigratedPostgres.Login LOGIN = MigratedPostgres.createLogin("lufilt_api");
    static final DataSource DATA_SOURCE = LOGIN.dataSource();
    static final JdbcClient JDBC = JdbcClient.create(DATA_SOURCE);
    static final OutboxRepository OUTBOX = new JdbcOutboxRepository(JDBC, SCHEMA);
    static final TransactionTemplate TX = new TransactionTemplate(new DataSourceTransactionManager(DATA_SOURCE));
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final Duration LONG_POLL = Duration.ofMinutes(10);

    final OutboxWriter writer = new OutboxWriter(OUTBOX, JSON);
    final List<SmartLifecycle> started = new ArrayList<>();
    final String topic = "test.outbox." + UUID.randomUUID();

    @BeforeEach
    void clean() {
        JDBC.sql("DELETE FROM account.outbox_event").update();
        SharedKafka.createTopic(topic, 1);
    }

    @AfterEach
    void stopAll() {
        started.reversed().forEach(SmartLifecycle::stop);
    }

    @Test
    void 트랜잭션_밖에서는_쓰지_않는다() {
        assertThatIllegalStateException()
                .isThrownBy(() -> writer.append(topic, "k", "test.created.v1", Instant.now(), Map.of("a", 1)));
        assertThat(count()).isZero();
    }

    @Test
    void 롤백하면_outbox_행도_없다() {
        TX.executeWithoutResult(status -> {
            writer.append(topic, "k", "test.created.v1", Instant.now(), Map.of("a", 1));
            status.setRollbackOnly();
        });
        assertThat(count()).isZero();
    }

    @Test
    void 커밋하면_알림으로_바로_발행하고_봉투의_eventId는_행과_같다() {
        var listener = startListener();
        startPublisher(listener, realKafka(Map.of()), "pod-a", LONG_POLL);   // 주기 확인으로는 안 나가게 길게

        var occurredAt = Instant.parse("2026-12-01T00:15:00Z");
        var eventId = TX.execute(s -> writer.append(topic, "topic-1", "test.created.v1", occurredAt, Map.of("n", 7)));

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(row(eventId).get("published_at")).isNotNull());
        var records = consume(topic, 1);
        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.key()).isEqualTo("topic-1");
            JsonNode envelope = JSON.readTree(record.value());
            assertThat(envelope.get("eventId").asString()).isEqualTo(eventId.toString());
            assertThat(envelope.get("type").asString()).isEqualTo("test.created.v1");
            assertThat(Instant.parse(envelope.get("occurredAt").asString())).isEqualTo(occurredAt);
            assertThat(envelope.get("data").get("n").asInt()).isEqualTo(7);
        });
        assertThat(row(eventId).get("claimed_by")).isNull();
    }

    @Test
    void 알림이_없어도_주기_확인으로_발행() {
        var listener = startListener();
        startPublisher(listener, realKafka(Map.of()), "pod-a", Duration.ofMillis(300));
        await().until(listener::isConnected);

        var eventId = insertWithoutNotify();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(row(eventId).get("published_at")).isNotNull());
        assertThat(consume(topic, 1)).hasSize(1);
    }

    @Test
    void 전송이_실패하면_완료로_기록하지_않고_선점을_푼다() {
        var failing = new FakeKafka(() -> CompletableFuture.failedFuture(new KafkaException("broker down")));
        var listener = startListener();
        startPublisher(listener, failing, "pod-a", Duration.ofMillis(200));

        var eventId = TX.execute(s -> writer.append(topic, "k", "test.created.v1", Instant.now(), Map.of()));

        await().atMost(Duration.ofSeconds(5)).until(() -> failing.calls.get() >= 2);   // 풀린 행을 다음 주기에 다시 보냄
        var status = row(eventId);
        assertThat(status.get("published_at")).isNull();
    }

    @Test
    void 선점_기한은_delivery_timeout_더하기_10초() {
        var kafka = realKafka(Map.of(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 3_000, ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 1_000));
        var publisher = new OutboxPublisher(OUTBOX, kafka, startListener(), "pod-a", OutboxPublisherSettings.DEFAULT);

        assertThat(publisher.lease()).isEqualTo(Duration.ofSeconds(13));
        assertThat(new OutboxPublisher(OUTBOX, realKafka(Map.of()), startListener(), "pod-a",
                OutboxPublisherSettings.DEFAULT).lease()).isEqualTo(Duration.ofSeconds(130));
    }

    @Test
    void 진행_중인_전송은_기한_안에_다시_가져가지_않고_기한이_지나면_다른_발행기가_가져간다() {
        // 기한을 짧게: delivery.timeout.ms 1초 → 기한 11초
        var shortTimeout = Map.<String, Object>of(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 1_000,
                ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 500);
        var hung = new FakeKafka(shortTimeout, CompletableFuture::new);   // ACK도 실패도 오지 않음(멈춘 발행기)
        var listener = startListener();
        startPublisher(listener, hung, "pod-a", LONG_POLL, Duration.ofSeconds(1));

        var eventId = TX.execute(s -> writer.append(topic, "k", "test.created.v1", Instant.now(), Map.of()));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(row(eventId).get("claimed_by")).isEqualTo("pod-a"));
        // 기한은 DB 시각으로 선점 시각 + 11초(느린 CI를 감안해 아래쪽은 넉넉히)
        assertThat(secondsUntilLeaseEnds(eventId)).isBetween(8.0, 11.0);

        startPublisher(listener, realKafka(shortTimeout), "pod-b", Duration.ofMillis(300));

        // 기한 안에는 pod-b가 여러 번 확인해도 pod-a 선점 유지
        await().during(Duration.ofMillis(1500)).atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(row(eventId).get("claimed_by")).isEqualTo("pod-a"));
        // 기한이 지날 때까지 기다리지 않고 DB의 기한을 지난 시각으로 옮기면 pod-b가 가져가 발행
        expireLease(eventId);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(row(eventId).get("published_at")).isNotNull());
        assertThat(consume(topic, 1)).hasSize(1);
    }

    @Test
    void 발행기_두_개가_동시에_돌아도_이벤트는_한_번씩만_나간다() {
        var listener = startListener();
        startPublisher(listener, realKafka(Map.of()), "pod-a", Duration.ofMillis(200), 20);
        startPublisher(listener, realKafka(Map.of()), "pod-b", Duration.ofMillis(200), 20);

        var ids = TX.execute(s -> IntStream.range(0, 200)
                .mapToObj(i -> writer.append(topic, "k" + (i % 6), "test.created.v1", Instant.now(), Map.of("i", i)))
                .toList());

        await().atMost(Duration.ofSeconds(20)).until(() -> unpublished() == 0);
        var records = consume(topic, ids.size());
        var eventIds = records.stream().map(r -> JSON.readTree(r.value()).get("eventId").asString()).toList();
        assertThat(eventIds).hasSize(200).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(ids.stream().map(UUID::toString).toList());
    }

    @Test
    void 종료하면_ACK를_못_받은_행의_선점을_풀고_끝낸다() {
        var hung = new FakeKafka(CompletableFuture::new);
        var listener = startListener();
        var publisher = startPublisher(listener, hung, "pod-a", LONG_POLL, Duration.ofSeconds(1));

        var eventId = TX.execute(s -> writer.append(topic, "k", "test.created.v1", Instant.now(), Map.of()));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(row(eventId).get("claimed_by")).isEqualTo("pod-a"));

        var before = Instant.now();
        publisher.stop();
        started.remove(publisher);

        assertThat(Duration.between(before, Instant.now())).isBetween(Duration.ofMillis(900), Duration.ofSeconds(5));
        assertThat(publisher.isRunning()).isFalse();
        var status = row(eventId);
        assertThat(status.get("claimed_by")).isNull();
        assertThat(status.get("published_at")).isNull();
    }

    // ---- 도우미 ----

    PgNotificationListener startListener() {
        var listener = new PgNotificationListener(DATA_SOURCE, Duration.ofMillis(200));
        listener.start();
        started.add(listener);
        return listener;
    }

    OutboxPublisher startPublisher(PgNotificationListener listener, KafkaTemplate<String, String> kafka,
                                   String instanceId, Duration pollInterval) {
        return startPublisher(listener, kafka, instanceId, pollInterval, Duration.ofSeconds(5), 100);
    }

    OutboxPublisher startPublisher(PgNotificationListener listener, KafkaTemplate<String, String> kafka,
                                   String instanceId, Duration pollInterval, Duration shutdownTimeout) {
        return startPublisher(listener, kafka, instanceId, pollInterval, shutdownTimeout, 100);
    }

    OutboxPublisher startPublisher(PgNotificationListener listener, KafkaTemplate<String, String> kafka,
                                   String instanceId, Duration pollInterval, int batchSize) {
        return startPublisher(listener, kafka, instanceId, pollInterval, Duration.ofSeconds(5), batchSize);
    }

    OutboxPublisher startPublisher(PgNotificationListener listener, KafkaTemplate<String, String> kafka,
                                   String instanceId, Duration pollInterval, Duration shutdownTimeout, int batchSize) {
        var publisher = new OutboxPublisher(OUTBOX, kafka, listener, instanceId,
                new OutboxPublisherSettings(batchSize, pollInterval, shutdownTimeout));
        publisher.start();
        started.add(publisher);
        return publisher;
    }

    static Map<String, Object> producerProps(Map<String, Object> overrides) {
        var props = new HashMap<String, Object>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, SharedKafka.bootstrapServers());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.putAll(overrides);
        return props;
    }

    static KafkaTemplate<String, String> realKafka(Map<String, Object> overrides) {
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(producerProps(overrides)));
    }

    /** send만 바꾼 KafkaTemplate. 선점 기한 계산에는 프로듀서 설정을 그대로 씀 */
    static class FakeKafka extends KafkaTemplate<String, String> {

        final AtomicInteger calls = new AtomicInteger();
        final Supplier<CompletableFuture<SendResult<String, String>>> result;

        FakeKafka(Supplier<CompletableFuture<SendResult<String, String>>> result) {
            this(Map.of(), result);
        }

        FakeKafka(Map<String, Object> overrides, Supplier<CompletableFuture<SendResult<String, String>>> result) {
            super(new DefaultKafkaProducerFactory<>(producerProps(overrides)));
            this.result = result;
        }

        @Override
        public CompletableFuture<SendResult<String, String>> send(String topic, String key, String data) {
            calls.incrementAndGet();
            return result.get();
        }
    }

    UUID insertWithoutNotify() {
        return JDBC.sql("INSERT INTO account.outbox_event (topic, message_key, payload) VALUES (:t, 'k', '{}'::jsonb) RETURNING event_id")
                .param("t", topic).query(UUID.class).single();
    }

    Map<String, Object> row(UUID eventId) {
        return JDBC.sql("SELECT claimed_by, published_at FROM account.outbox_event WHERE event_id = :id")
                .param("id", eventId).query().singleRow();
    }

    /** 선점 기한까지 남은 초(DB 시각 기준) */
    double secondsUntilLeaseEnds(UUID eventId) {
        return JDBC.sql("SELECT extract(epoch FROM claimed_until - now()) FROM account.outbox_event WHERE event_id = :id")
                .param("id", eventId).query(Double.class).single();
    }

    /** 선점 기한을 지난 시각으로 옮김. 발행기의 선점 조건(claimed_until < now())이 DB 시각이라 기다리지 않고 기한 만료를 만듦 */
    void expireLease(UUID eventId) {
        JDBC.sql("UPDATE account.outbox_event SET claimed_until = now() - interval '1 second' WHERE event_id = :id")
                .param("id", eventId).update();
    }

    long count() {
        return JDBC.sql("SELECT count(*) FROM account.outbox_event").query(Long.class).single();
    }

    long unpublished() {
        return JDBC.sql("SELECT count(*) FROM account.outbox_event WHERE published_at IS NULL").query(Long.class).single();
    }

    /** 토픽 처음부터 읽음. 기대 건수를 받은 뒤에도 1초 더 읽어 중복을 잡음 */
    static List<ConsumerRecord<String, String>> consume(String topic, int expected) {
        var props = Map.<String, Object>of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, SharedKafka.bootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        var records = new ArrayList<ConsumerRecord<String, String>>();
        try (var consumer = new KafkaConsumer<String, String>(props)) {
            consumer.subscribe(List.of(topic));
            var deadline = Instant.now().plusSeconds(15);
            Instant extraUntil = null;
            while (Instant.now().isBefore(deadline) && (extraUntil == null || Instant.now().isBefore(extraUntil))) {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
                if (extraUntil == null && records.size() >= expected) {
                    extraUntil = Instant.now().plusSeconds(1);
                }
            }
        }
        return records;
    }
}

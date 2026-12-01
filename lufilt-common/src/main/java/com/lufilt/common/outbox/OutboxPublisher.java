package com.lufilt.common.outbox;

import com.lufilt.common.pg.PgNotificationListener;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * outbox 발행기. 설계: docs/design/arch-1.5-kafka.md
 * <ul>
 *   <li>outbox_&lt;스키마&gt; 알림으로 깨고, 놓친 알림은 주기 확인(기본 10초)으로 보완</li>
 *   <li>FOR UPDATE SKIP LOCKED로 선점(claimed_by, claimed_until)하고 커밋한 뒤 트랜잭션 밖에서 전송</li>
 *   <li>published_at은 브로커 ACK 뒤에만 기록. 전송 실패면 선점을 풀어 다음 주기에 다시 보냄</li>
 *   <li>선점 기한 = 프로듀서 delivery.timeout.ms + 10초. 진행 중인 전송은 기한 안에 ACK나 실패로 끝나므로
 *       다른 발행기가 다시 가져가지 않음. 발행기가 죽으면 기한 뒤 다른 발행기가 가져감</li>
 *   <li>종료 때 새 선점을 멈추고 보낸 건의 ACK를 종료 제한 시간까지 기다린 뒤, 못 받은 행의 선점을 풂</li>
 * </ul>
 * 스프링 빈 애너테이션이 없으므로 서비스 설정에서 빈으로 등록한다(SmartLifecycle로 시작·종료).
 */
public class OutboxPublisher implements SmartLifecycle {

    /**
     * 스프링 부트 웹 서버 graceful shutdown(WebServerGracefulShutdownLifecycle)과 같은 단계.
     * 같은 단계는 함께 멈추므로 HTTP 요청 마무리와 ACK 대기가 한 번의 종료 제한 시간(45초) 안에서 같이 진행됨
     */
    public static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 1024;

    /** 선점 기한에 더하는 여유 */
    static final Duration LEASE_MARGIN = Duration.ofSeconds(10);
    /** 프로듀서 delivery.timeout.ms 기본값 */
    static final Duration DEFAULT_DELIVERY_TIMEOUT = Duration.ofMillis(120_000);

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    /**
     * @param batchSize       한 번에 선점할 행 수
     * @param pollInterval    알림이 없을 때 확인 주기
     * @param shutdownTimeout 종료 때 ACK를 기다리는 최대 시간(graceful shutdown 제한 안)
     */
    public record Settings(int batchSize, Duration pollInterval, Duration shutdownTimeout) {

        public static final Settings DEFAULT = new Settings(100, Duration.ofSeconds(10), Duration.ofSeconds(45));

        public Settings {
            if (batchSize < 1) {
                throw new IllegalArgumentException("batchSize는 1 이상");
            }
            Objects.requireNonNull(pollInterval, "pollInterval");
            Objects.requireNonNull(shutdownTimeout, "shutdownTimeout");
        }
    }

    private record Row(UUID eventId, String topic, String messageKey, String payload, OffsetDateTime createdAt) {
    }

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final PgNotificationListener listener;
    private final String schema;
    private final String instanceId;
    private final Settings settings;
    private final Duration lease;
    private final String claimSql;
    private final String publishedSql;
    private final String releaseSql;
    private final String releaseAllSql;

    private final Semaphore wakeup = new Semaphore(0);
    private final Set<CompletableFuture<?>> inFlight = ConcurrentHashMap.newKeySet();

    private volatile boolean running;
    private boolean subscribed;
    private Thread thread;
    private ExecutorService callbacks;

    /**
     * @param jdbc       서비스 커넥션 풀의 JdbcClient. 선점·완료 기록은 각각 한 문장(자동 커밋)
     * @param kafka      서비스 설정(acks=all, 멱등 프로듀서)의 KafkaTemplate
     * @param listener   Pod의 LISTEN 연결. outbox_&lt;스키마&gt; 채널만 구독함
     * @param schema     outbox_event가 있는 서비스 스키마
     * @param instanceId 선점한 발행기 표시(claimed_by, 64자 이하). 보통 Pod 이름
     */
    public OutboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka, PgNotificationListener listener,
                           String schema, String instanceId, Settings settings) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.kafka = Objects.requireNonNull(kafka, "kafka");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.schema = OutboxSchemas.requireValid(schema);
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        if (instanceId.isBlank() || instanceId.length() > 64) {
            throw new IllegalArgumentException("instanceId는 1~64자");
        }
        this.settings = Objects.requireNonNull(settings, "settings");
        this.lease = deliveryTimeout(kafka).plus(LEASE_MARGIN);

        this.claimSql = """
                UPDATE %1$s.outbox_event
                   SET claimed_by = :me, claimed_until = now() + make_interval(secs => :leaseSeconds)
                 WHERE event_id IN (SELECT event_id FROM %1$s.outbox_event
                                     WHERE published_at IS NULL
                                       AND (claimed_until IS NULL OR claimed_until < now())
                                     ORDER BY created_at
                                     LIMIT :limit
                                       FOR UPDATE SKIP LOCKED)
                RETURNING event_id, topic, message_key, payload::text, created_at""".formatted(schema);
        // 이미 발행된 건 누가 선점했든 완료로 기록(기한이 지나 다른 발행기가 가져갔어도 중복 발행을 줄임)
        this.publishedSql = """
                UPDATE %s.outbox_event SET published_at = now(), claimed_by = NULL, claimed_until = NULL
                 WHERE event_id = :id AND published_at IS NULL""".formatted(schema);
        this.releaseSql = """
                UPDATE %s.outbox_event SET claimed_by = NULL, claimed_until = NULL
                 WHERE event_id = :id AND claimed_by = :me AND published_at IS NULL""".formatted(schema);
        this.releaseAllSql = """
                UPDATE %s.outbox_event SET claimed_by = NULL, claimed_until = NULL
                 WHERE claimed_by = :me AND published_at IS NULL""".formatted(schema);
    }

    /** 선점 기한 = delivery.timeout.ms + 10초 */
    public Duration lease() {
        return lease;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        if (!subscribed) {
            listener.subscribe(OutboxSchemas.channel(schema), this::wake);
            subscribed = true;
        }
        running = true;
        callbacks = Executors.newVirtualThreadPerTaskExecutor();
        thread = Thread.ofVirtual().name("outbox-" + schema).start(this::loop);
        log.info("outbox 발행기 시작 schema={} lease={} settings={}", schema, lease, settings);
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        var deadline = Instant.now().plus(settings.shutdownTimeout());
        running = false;   // 새 선점을 멈춤
        wakeup.release();
        try {
            thread.join(remaining(deadline));
            var pending = inFlight.toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(pending).get(remaining(deadline).toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("종료 제한 시간 안에 ACK를 다 받지 못함 schema={} 남은 전송={}", schema, inFlight.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("종료 중 전송 대기 오류 schema={}", schema, e);
        } finally {
            var released = jdbc.sql(releaseAllSql).param("me", instanceId).update();
            callbacks.shutdown();
            log.info("outbox 발행기 종료 schema={} 선점 해제={}", schema, released);
        }
    }

    /** 같은 단계의 다른 구성 요소와 함께 멈추도록 비동기로 멈춤 */
    @Override
    public void stop(Runnable callback) {
        Thread.ofVirtual().name("outbox-stop-" + schema).start(() -> {
            try {
                stop();
            } finally {
                callback.run();
            }
        });
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    private void wake() {
        wakeup.release();
    }

    private void loop() {
        while (running) {
            try {
                wakeup.tryAcquire(settings.pollInterval().toMillis(), TimeUnit.MILLISECONDS);
                wakeup.drainPermits();
                // 한 번에 다 못 가져왔으면 바로 다음 묶음
                while (running && publishBatch() == settings.batchSize()) {
                    wakeup.drainPermits();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                log.error("outbox 발행 주기 오류 schema={}", schema, e);
            }
        }
    }

    private int publishBatch() {
        var rows = jdbc.sql(claimSql)
                .param("me", instanceId)
                .param("leaseSeconds", lease.toMillis() / 1000.0)
                .param("limit", settings.batchSize())
                .query(Row.class)
                .list()
                .stream()
                .sorted(Comparator.comparing(Row::createdAt))
                .toList();
        for (var row : rows) {
            if (!running) {
                release(row.eventId());   // 종료 중이면 보내지 않고 선점을 풂
                continue;
            }
            send(row);
        }
        return rows.size();
    }

    private void send(Row row) {
        CompletableFuture<?> done;
        try {
            done = kafka.send(row.topic(), row.messageKey(), row.payload())
                    .handleAsync((result, error) -> {
                        if (error == null) {
                            jdbc.sql(publishedSql).param("id", row.eventId()).update();
                        } else {
                            log.warn("outbox 전송 실패, 선점 해제 eventId={} topic={}", row.eventId(), row.topic(), error);
                            release(row.eventId());
                        }
                        return null;
                    }, callbacks);
        } catch (RuntimeException e) {
            log.warn("outbox 전송 실패, 선점 해제 eventId={} topic={}", row.eventId(), row.topic(), e);
            release(row.eventId());
            return;
        }
        inFlight.add(done);
        done.whenComplete((r, e) -> inFlight.remove(done));
    }

    private void release(UUID eventId) {
        jdbc.sql(releaseSql).param("id", eventId).param("me", instanceId).update();
    }

    private static Duration remaining(Instant deadline) {
        var left = Duration.between(Instant.now(), deadline);
        return left.isNegative() ? Duration.ZERO : left;
    }

    private static Duration deliveryTimeout(KafkaTemplate<String, String> kafka) {
        var value = kafka.getProducerFactory().getConfigurationProperties().get(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG);
        return value == null ? DEFAULT_DELIVERY_TIMEOUT : Duration.ofMillis(Long.parseLong(value.toString()));
    }
}

package com.lufilt.messaging.outbox;

import com.lufilt.messaging.outbox.repository.OutboxRepository;
import com.lufilt.messaging.pg.PgNotificationListener;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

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
 * DB 작업은 {@link OutboxRepository}가 맡음.
 * 스프링 빈 애너테이션이 없으므로 서비스 설정에서 빈으로 등록한다(SmartLifecycle로 시작, 종료).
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

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final PgNotificationListener listener;
    private final String schema;
    private final String instanceId;
    private final OutboxPublisherSettings settings;
    private final Duration lease;

    private final Semaphore wakeup = new Semaphore(0);
    private final Set<CompletableFuture<?>> inFlight = ConcurrentHashMap.newKeySet();

    private volatile boolean running;
    private boolean subscribed;
    private Thread thread;
    private ExecutorService callbacks;

    /**
     * @param outbox     서비스 스키마의 outbox 저장소. 선점, 완료 기록은 각각 한 문장(자동 커밋)
     * @param kafka      서비스 설정(acks=all, 멱등 프로듀서)의 KafkaTemplate
     * @param listener   Pod의 LISTEN 연결. outbox_&lt;스키마&gt; 채널만 구독함
     * @param instanceId 선점한 발행기 표시(claimed_by, 64자 이하). 보통 Pod 이름
     */
    public OutboxPublisher(OutboxRepository outbox, KafkaTemplate<String, String> kafka, PgNotificationListener listener,
                           String instanceId, OutboxPublisherSettings settings) {
        this.outbox = Objects.requireNonNull(outbox, "outbox");
        this.kafka = Objects.requireNonNull(kafka, "kafka");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.schema = outbox.schema();
        this.instanceId = requireInstanceId(instanceId);
        this.settings = Objects.requireNonNull(settings, "settings");
        this.lease = leaseOf(kafka);
    }

    /** claimed_by 컬럼 길이(64자)에 맞는지 확인 */
    private static String requireInstanceId(String instanceId) {
        if (instanceId == null || instanceId.isBlank() || instanceId.length() > 64) {
            throw new IllegalArgumentException("instanceId는 1~64자");
        }
        return instanceId;
    }

    /** 선점 기한 = 프로듀서 delivery.timeout.ms + 10초 */
    private static Duration leaseOf(KafkaTemplate<String, String> kafka) {
        Object value = kafka.getProducerFactory().getConfigurationProperties().get(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG);
        Duration deliveryTimeout = value == null ? DEFAULT_DELIVERY_TIMEOUT : Duration.ofMillis(Long.parseLong(value.toString()));
        return deliveryTimeout.plus(LEASE_MARGIN);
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
        Instant deadline = Instant.now().plus(settings.shutdownTimeout());
        running = false;   // 새 선점을 멈춤
        wakeup.release();
        try {
            thread.join(remaining(deadline));
            CompletableFuture<?>[] pending = inFlight.toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(pending).get(remaining(deadline).toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("종료 제한 시간 안에 ACK를 다 받지 못함 schema={} 남은 전송={}", schema, inFlight.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("종료 중 전송 대기 오류 schema={}", schema, e);
        } finally {
            int released = outbox.releaseAll(instanceId);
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
        List<OutboxRow> rows = outbox.claim(instanceId, lease, settings.batchSize())
                .stream()
                .sorted(Comparator.comparing(OutboxRow::createdAt))
                .toList();
        for (OutboxRow row : rows) {
            if (!running) {
                release(row.eventId());   // 종료 중이면 보내지 않고 선점을 풂
                continue;
            }
            send(row);
        }
        return rows.size();
    }

    private void send(OutboxRow row) {
        CompletableFuture<?> done;
        try {
            done = kafka.send(row.topic(), row.messageKey(), row.payload())
                    .handleAsync((result, error) -> {
                        if (error == null) {
                            outbox.markPublished(row.eventId());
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
        outbox.release(eventId, instanceId);
    }

    private static Duration remaining(Instant deadline) {
        Duration left = Duration.between(Instant.now(), deadline);
        return left.isNegative() ? Duration.ZERO : left;
    }

}
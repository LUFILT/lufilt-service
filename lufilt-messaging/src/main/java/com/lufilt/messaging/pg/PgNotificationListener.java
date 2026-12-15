package com.lufilt.messaging.pg;

import org.postgresql.PGConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * PostgreSQL LISTEN 전용 연결. Pod당 1개를 커넥션 풀 밖에 두고 채널별로 나눠 쓴다(설계 core-3.6).
 * 채널마다 처리기를 등록하면 알림이 올 때 호출한다. 연결이 끊겼다 다시 붙으면 끊긴 동안의 알림은
 * PostgreSQL이 보관하지 않으므로 모든 처리기를 한 번씩 호출한다.
 * <p>
 * 처리기는 알림 스레드에서 호출되므로 짧게 끝내야 한다(무거운 일은 다른 스레드로 넘김).
 * 스프링 빈 애너테이션이 없으므로 서비스 설정에서 빈으로 등록한다(SmartLifecycle로 시작, 종료).
 */
public class PgNotificationListener implements SmartLifecycle {

    /** 발행기 등 처리기를 등록하는 구성 요소(OutboxPublisher.PHASE)보다 먼저 시작하고 나중에 끝남 */
    public static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 2048;

    private static final Logger log = LoggerFactory.getLogger(PgNotificationListener.class);
    private static final Pattern CHANNEL = Pattern.compile("[a-z_][a-z0-9_]*");
    private static final Duration WAIT = Duration.ofSeconds(1);

    private final DataSource dataSource;
    private final Duration reconnectDelay;
    private final Map<String, List<Runnable>> handlers = new ConcurrentHashMap<>();

    private volatile boolean running;
    private volatile boolean connected;
    private Thread thread;

    /**
     * @param dataSource     풀을 거치지 않는 연결을 주는 DataSource
     * @param reconnectDelay 연결이 끊겼을 때 다시 붙기 전 대기
     */
    public PgNotificationListener(DataSource dataSource, Duration reconnectDelay) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.reconnectDelay = Objects.requireNonNull(reconnectDelay, "reconnectDelay");
    }

    /** 채널 처리기를 등록한다. 실행 중에 등록해도 다음 대기 주기(최대 1초)에 LISTEN 한다 */
    public void subscribe(String channel, Runnable handler) {
        if (!CHANNEL.matcher(channel).matches()) {
            throw new IllegalArgumentException("채널 이름 형식이 아님: " + channel);
        }
        Objects.requireNonNull(handler, "handler");
        handlers.computeIfAbsent(channel, c -> new CopyOnWriteArrayList<>()).add(handler);
    }

    /** LISTEN 연결이 살아 있는지(상태 확인용) */
    public boolean isConnected() {
        return connected;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        thread = Thread.ofVirtual().name("pg-listen").start(this::loop);
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(WAIT.multipliedBy(5));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    private void loop() {
        while (running) {
            try (Connection connection = dataSource.getConnection()) {
                listenLoop(connection);
            } catch (SQLException | RuntimeException e) {
                if (running) {
                    log.warn("LISTEN 연결 끊김, {} 뒤 다시 연결", reconnectDelay, e);
                }
            } finally {
                connected = false;
            }
            if (running) {
                sleep(reconnectDelay);
            }
        }
    }

    // LISTEN과 알림 대기는 PostgreSQL 드라이버 연결에서만 할 수 있어 JDBC 연결을 직접 씀
    private void listenLoop(Connection connection) throws SQLException {
        connection.setAutoCommit(true);
        var pg = connection.unwrap(PGConnection.class);
        Set<String> listening = new HashSet<>();
        listenNew(connection, listening);
        connected = true;
        log.info("LISTEN 연결됨 channels={}", listening);
        // 끊긴 동안 놓친 알림을 메우려고 연결 직후 모든 처리기를 한 번 부름
        listening.forEach(this::dispatch);

        while (running) {
            var notifications = pg.getNotifications((int) WAIT.toMillis());
            if (notifications != null) {
                Set<String> channels = new HashSet<>();
                for (var n : notifications) {
                    channels.add(n.getName());
                }
                channels.forEach(this::dispatch);
            }
            var added = listenNew(connection, listening);
            added.forEach(this::dispatch);
        }
    }

    private Set<String> listenNew(Connection connection, Set<String> listening) throws SQLException {
        Set<String> added = new HashSet<>();
        for (var channel : handlers.keySet()) {
            if (listening.add(channel)) {
                try (var statement = connection.createStatement()) {
                    statement.execute("LISTEN " + channel);   // 이름은 subscribe에서 형식 확인
                }
                added.add(channel);
            }
        }
        return added;
    }

    private void dispatch(String channel) {
        for (var handler : handlers.getOrDefault(channel, List.of())) {
            try {
                handler.run();
            } catch (RuntimeException e) {
                log.error("알림 처리기 오류 channel={}", channel, e);
            }
        }
    }

    private void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

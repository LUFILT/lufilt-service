package com.lufilt.collector.messaging.infra;

import com.lufilt.collector.LufiltCollectorApplication;
import com.lufilt.messaging.outbox.OutboxPublisher;
import com.lufilt.messaging.pg.PgNotificationListener;
import com.lufilt.messaging.testing.SharedKafka;
import com.lufilt.db.MigratedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** 앱이 뜨면 LISTEN 연결과 outbox 발행기가 시작되고, 앱을 닫으면 멈추는지 확인 */
class MessagingLifecycleTests {

    @Test
    void 앱과_함께_시작하고_종료한다() {
        var login = MigratedPostgres.createLogin("lufilt_collector");
        var app = new SpringApplicationBuilder(LufiltCollectorApplication.class)
                .run(
                        "--spring.datasource.url=" + login.url(),
                        "--spring.datasource.username=" + login.username(),
                        "--spring.datasource.password=" + login.password(),
                        "--spring.kafka.bootstrap-servers=" + SharedKafka.bootstrapServers(),
                        "--server.port=0");

        var listener = app.getBean(PgNotificationListener.class);
        var publisher = app.getBean(OutboxPublisher.class);
        assertThat(publisher.isRunning()).isTrue();
        await().atMost(Duration.ofSeconds(10)).until(listener::isConnected);

        app.close();

        assertThat(publisher.isRunning()).isFalse();
        assertThat(listener.isRunning()).isFalse();
        assertThat(listener.isConnected()).isFalse();
    }
}

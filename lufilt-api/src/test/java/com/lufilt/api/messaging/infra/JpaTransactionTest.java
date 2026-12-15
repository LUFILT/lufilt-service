package com.lufilt.api.messaging.infra;

import com.lufilt.messaging.consumer.ProcessedEventHandler;
import com.lufilt.messaging.testing.ServiceTestProperties;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * JPA와 JdbcClient는 같은 트랜잭션에 묶임(JpaTransactionManager). 한 서비스 메서드 안에서 섞어 써도 함께 커밋, 롤백되는지 테스트
 */
@SpringBootTest
class JpaTransactionTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ServiceTestProperties.register(registry, "lufilt_api");
    }

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    ProcessedEventHandler handler;

    @Autowired
    EntityManager entityManager;

    @Autowired
    JdbcClient jdbc;

    @Test
    void 트랜잭션_관리자_JPA() {
        assertThat(txManager).isInstanceOf(JpaTransactionManager.class);
    }

    @Test
    void 이벤트_처리에서_JPA로_쓰다가_실패하면_소비_기록도_함께_롤백된다() {
        var eventId = UUID.randomUUID();
        var topic = "test.jpa." + eventId;
        var message = """
                {"eventId":"%s","type":"test.jpa.v1","occurredAt":"2026-12-06T00:00:00Z","data":{}}""".formatted(eventId);

        assertThatIllegalStateException().isThrownBy(() -> handler.handle(message, Map.class, envelope -> {
            entityManager.createNativeQuery("""
                            INSERT INTO account.outbox_event (topic, message_key, payload)
                            VALUES (:topic, 'k', CAST('{}' AS jsonb))""")
                    .setParameter("topic", topic)
                    .executeUpdate();
            throw new IllegalStateException("업무 처리 실패");
        }));

        assertThat(jdbc.sql("SELECT count(*) FROM account.processed_event WHERE event_id = :id")
                .param("id", eventId).query(Long.class).single()).as("소비 기록 롤백").isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM account.outbox_event WHERE topic = :t")
                .param("t", topic).query(Long.class).single()).as("JPA 쓰기 롤백").isZero();
    }
}
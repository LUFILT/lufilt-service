package com.lufilt.collector;

import com.lufilt.db.MigratedPostgres;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** 앱이 인프라가 만든 서비스 로그인 계정(lufilt_collector 역할)으로 DB에 붙는지 확인 */
@SpringBootTest
class LufiltCollectorApplicationTests {

    static final MigratedPostgres.Login LOGIN = MigratedPostgres.createLogin("lufilt_collector");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", LOGIN::url);
        registry.add("spring.datasource.username", LOGIN::username);
        registry.add("spring.datasource.password", LOGIN::password);
        // 이 테스트는 Kafka에 연결하지 않음(발행·소비 테스트는 Kafka 컨테이너 사용)
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9092");
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void 서비스_로그인_계정으로_접속() {
        assertThat(jdbc.sql("SELECT current_user").query(String.class).single()).isEqualTo(LOGIN.username());
        assertThat(jdbc.sql("SELECT pg_has_role(current_user, 'lufilt_collector', 'MEMBER')").query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT rolsuper OR rolcreaterole OR rolcreatedb FROM pg_roles WHERE rolname = current_user")
                .query(Boolean.class).single()).isFalse();
    }

    @Test
    void 커넥션_풀과_세션_설정() {
        assertThat(dataSource).isInstanceOfSatisfying(HikariDataSource.class,
                hikari -> assertThat(hikari.getMaximumPoolSize()).isEqualTo(4));
        assertThat(jdbc.sql("SHOW idle_in_transaction_session_timeout").query(String.class).single()).isEqualTo("10s");
    }
}

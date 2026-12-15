package com.lufilt.pipeline;

import com.lufilt.messaging.testing.ServiceTestProperties;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** 앱이 인프라가 만든 서비스 로그인 계정(lufilt_pipeline 역할)으로 DB에 붙는지 확인 */
@SpringBootTest
class LufiltPipelineApplicationTests {

    static String login;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        login = ServiceTestProperties.register(registry, "lufilt_pipeline");
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    Environment env;

    @Test
    void 서비스_로그인_계정으로_접속() {
        assertThat(jdbc.sql("SELECT current_user").query(String.class).single()).isEqualTo(login);
        assertThat(jdbc.sql("SELECT pg_has_role(current_user, 'lufilt_pipeline', 'MEMBER')").query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT rolsuper OR rolcreaterole OR rolcreatedb FROM pg_roles WHERE rolname = current_user")
                .query(Boolean.class).single()).isFalse();
    }

    @Test
    void 커넥션_풀과_세션_설정() {
        assertThat(dataSource).isInstanceOfSatisfying(HikariDataSource.class,
                hikari -> assertThat(hikari.getMaximumPoolSize()).isEqualTo(12));
        assertThat(jdbc.sql("SHOW idle_in_transaction_session_timeout").query(String.class).single()).isEqualTo("10s");
    }

    /** 서비스 yml에 각자 두는 공통 설정(설계 1.3, 1.10, 3.6). 다른 서비스 앱 테스트와 같은 값 */
    @Test
    void 공통_설정() {
        assertThat(env.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(env.getProperty("spring.flyway.enabled")).isEqualTo("false");
        assertThat(env.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isEqualTo("45s");
    }
}

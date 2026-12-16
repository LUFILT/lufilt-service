package com.lufilt.pipeline;

import com.lufilt.messaging.testing.ServiceTestProperties;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** 앱이 서비스 로그인 계정으로 뜨고, 커넥션 풀, DB 세션, 공통 설정이 설계대로인지 확인 */
@SpringBootTest
class LufiltPipelineApplicationTests {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ServiceTestProperties.register(registry, "lufilt_pipeline");
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    Environment env;

    @Autowired
    ApplicationContext context;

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
        assertThat(env.getProperty("spring.threads.virtual.enabled")).isEqualTo("true");
        assertThat(context.getBeanNamesForType(Flyway.class)).as("앱은 마이그레이션을 실행하지 않음").isEmpty();
        assertThat(env.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isEqualTo("45s");
    }
}

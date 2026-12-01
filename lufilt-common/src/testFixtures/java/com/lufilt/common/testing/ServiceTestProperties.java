package com.lufilt.common.testing;

import com.lufilt.db.MigratedPostgres;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * 서비스 스프링 테스트 공통 속성: 마이그레이션한 PG18에 서비스 로그인 계정으로 접속하고 테스트 Kafka를 씀.
 * 컨테이너는 JVM당 하나(MigratedPostgres, SharedKafka)를 같이 쓴다.
 */
public final class ServiceTestProperties {

    private ServiceTestProperties() {
    }

    /**
     * @param role 서비스 역할(lufilt_collector, lufilt_worker, lufilt_api). 로그인 계정을 새로 만들어 부여함
     * @return 만든 로그인 계정 이름
     */
    public static String register(DynamicPropertyRegistry registry, String role) {
        var login = MigratedPostgres.createLogin(role);
        registry.add("spring.datasource.url", login::url);
        registry.add("spring.datasource.username", login::username);
        registry.add("spring.datasource.password", login::password);
        registry.add("spring.kafka.bootstrap-servers", SharedKafka::bootstrapServers);
        return login.username();
    }
}

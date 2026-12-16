package com.lufilt.api.security;

import com.lufilt.messaging.testing.ServiceTestProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;

/** 기본은 모두 인증 필요, 프로브와 내부 API만 열림(설계 1.11, 2.3) */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ServiceTestProperties.register(registry, "lufilt_api");
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void 공개_API는_인증이_없으면_401() {
        assertThat(mvc.get().uri("/api/v1/me").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void 헬스_체크는_인증_없이_열림() {
        assertThat(mvc.get().uri("/actuator/health").exchange().getResponse().getStatus())
                .isNotEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void 내부_API는_인증_없이_닿음() {
        // 아직 내부 API가 없어 404. 401이 아니면 보안 필터를 통과한 것
        assertThat(mvc.get().uri("/internal/v1/rounds/latest").exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }
}

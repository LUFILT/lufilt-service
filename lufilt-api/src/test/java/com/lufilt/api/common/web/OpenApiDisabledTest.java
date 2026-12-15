package com.lufilt.api.common.web;

import com.lufilt.messaging.testing.ServiceTestProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 운영과 같은 기본값(API_DOCS_ENABLED 없음)이면 문서 주소가 열리지 않는지 확인
 */
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDisabledTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ServiceTestProperties.register(registry, "lufilt_api");
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void 기본값이면_문서는_열리지_않는다() {
        assertThat(mvc.get().uri("/v3/api-docs").exchange()).hasStatus4xxClientError();
        assertThat(mvc.get().uri("/swagger-ui/index.html").exchange()).hasStatus4xxClientError();
    }
}

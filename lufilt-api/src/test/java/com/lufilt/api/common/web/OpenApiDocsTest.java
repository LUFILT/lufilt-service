package com.lufilt.api.common.web;

import com.lufilt.api.common.error.ErrorCode;
import com.lufilt.messaging.testing.ServiceTestProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.io.UnsupportedEncodingException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * API_DOCS_ENABLED=true일 때 문서가 열리고 오류 코드 전체가 들어가는지 확인
 */
@SpringBootTest(properties = "API_DOCS_ENABLED=true")
@AutoConfigureMockMvc
class OpenApiDocsTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ServiceTestProperties.register(registry, "lufilt_api");
    }

    @Autowired
    MockMvcTester mvc;

    @Test
    void 문서에_오류코드_전체를_들여보낸다() throws UnsupportedEncodingException {
        var result = mvc.get().uri("/v3/api-docs").exchange();

        assertThat(result).hasStatusOk();
        var body = result.getResponse().getContentAsString();
        for (var code : ErrorCode.values()) {
            assertThat(body).as(code.name()).contains(code.name());
        }
    }
}

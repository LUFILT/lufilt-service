package com.lufilt.api.common.web;

import com.lufilt.api.common.error.ErrorCode;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * API 문서의 제목과 설명.
 * 설계: docs/design/core-2.1-endpoints.md, api-1-2-common-errors.md
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    @Bean
    OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Lufilt API")
                        .version("v1")
                        .description(errorCodeTable()));
    }

    static String errorCodeTable() {
        String rows = Arrays.stream(ErrorCode.values())
                .map(code -> "| " + code.httpStatus() + "| " + code.name()  + " |")
                .collect(Collectors.joining("\n"));
        return """
                오류 응답: RFC 9457 Problem Details + code 필드 형식.

                | HTTP | code |
                | --- | --- |
                """ + rows;
    }
}

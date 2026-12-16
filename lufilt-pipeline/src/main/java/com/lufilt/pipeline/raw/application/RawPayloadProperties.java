package com.lufilt.pipeline.raw.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * 원본 페이지 저장 설정.
 * retention은 S3 수명 주기 규칙과 같음
 * @param bucket
 * @param retention
 */
@Validated
@ConfigurationProperties("lufilt.pipeline.raw")
public record RawPayloadProperties(@NotBlank String bucket, @NotNull Duration retention) {
}
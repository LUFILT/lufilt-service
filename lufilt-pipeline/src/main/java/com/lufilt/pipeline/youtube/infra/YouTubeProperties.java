package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.collection.domain.ErrorClass;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

@Validated
@ConfigurationProperties("lufilt.youtube")
public record YouTubeProperties(@NotBlank String apiKey,
                                @DefaultValue("5") @Positive int forbiddenLimit,
                                @Valid @NotNull Request request,
                                @Valid @NotNull Retry retry,
                                @Valid @NotNull Errors errors) {

    /** 요청 값. part는 정제가 읽는 필드에 맞춤 */
    public record Request(@NotBlank String chartPart, @NotBlank String playlistItemsPart,
                          @Positive @Max(50) int maxResults) {
    }

    /** 5xx, 연결 실패, 시간 초과 재시도. 총 시도 = 1 + maxRetries */
    public record Retry(@PositiveOrZero int maxRetries, @NotNull Duration delay, @Positive double multiplier) {
    }

    /** 에러표: YouTube 응답 그대로(대소문자 구분) */
    public record Errors(@NotEmpty Map<ErrorClass, Set<String>> fail, @NotEmpty Set<String> skip) {
    }

    @Override
    public String toString() {
        return "YouTubeProperties[forbiddenLimit=" + forbiddenLimit + ", request=" + request + ", retry=" + retry
                + ", errors=" + errors + "]";
    }
}
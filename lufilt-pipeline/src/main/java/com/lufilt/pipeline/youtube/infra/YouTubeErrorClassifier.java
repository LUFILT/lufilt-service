package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.application.FetchSkipped;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 재시도가 끝난 YouTube 오류 응답을 건너뜀(FetchSkipped, 반환)이나 수집 실패(ExternalApiException, 던짐)로 바꿈.
 * 1. details[]의 ErrorInfo 사유 2. errors[] 사유 3. 상태 코드 순서로 판단. 사유 표는 yml(lufilt.youtube.errors)
 */
@Slf4j
@Component
@RequiredArgsConstructor
class YouTubeErrorClassifier {

    private final JsonMapper json;
    private final YouTubeProperties properties;

    FetchSkipped skippedOrThrow(String resource, int status, byte[] body, int quotaCost) {
        List<String> reasons = reasonsOf(body);
        for (String reason : reasons) {
            ErrorClass errorClass = failClassOf(reason);
            if (errorClass != null) {
                throw new ExternalApiException(errorClass, Platform.YOUTUBE, resource, status, reason, quotaCost);
            }
            if (properties.errors().skip().contains(reason)) {
                return new FetchSkipped(Platform.YOUTUBE, resource, status, reason, quotaCost);
            }
        }
        String reason = reasons.stream().findFirst().orElse(null);
        if (reason != null) {
            log.warn("YouTube 오류 사유가 표에 없어 상태 코드로 판단 resource={} status={} reason={}", resource, status, reason);
        }
        if (status == 403 || status == 404) {
            return new FetchSkipped(Platform.YOUTUBE, resource, status, reason, quotaCost);
        }
        throw new ExternalApiException(errorClassOf(status), Platform.YOUTUBE, resource, status, reason, quotaCost);
    }

    /** 실패 표에서 사유를 찾음. 없으면 null */
    private ErrorClass failClassOf(String reason) {
        for (Map.Entry<ErrorClass, Set<String>> entry : properties.errors().fail().entrySet()) {
            if (entry.getValue().contains(reason)) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** 사유로 정하지 못한 실패. 5xx는 재시도를 다 쓴 것. 그 밖의 4xx는 분류하지 않음(null) */
    private static ErrorClass errorClassOf(int status) {
        if (status >= 500) {
            return ErrorClass.SERVER;
        }
        if (status == 400) {
            return ErrorClass.SCHEMA;
        }
        if (status == 401) {
            return ErrorClass.AUTH;
        }
        if (status == 429) {
            return ErrorClass.RATE_LIMIT;
        }
        return null;
    }

    /** ErrorInfo 사유를 앞에, errors[] 사유를 뒤에 둠. 빈 값은 뺌. 본문을 못 읽으면 빈 목록 */
    private List<String> reasonsOf(byte[] body) {
        if (body == null || body.length == 0) {
            return List.of();
        }
        try {
            YouTubeErrorResponse response = json.readValue(body, YouTubeErrorResponse.class);
            if (response == null || response.error() == null) {
                return List.of();
            }
            List<String> reasons = new ArrayList<>();
            Optional.ofNullable(response.error().details()).orElse(List.of()).stream()
                    .filter(detail -> detail.isErrorInfo())
                    .map(detail -> detail.reason())
                    .filter(YouTubeErrorClassifier::hasText)
                    .forEach(reasons::add);
            Optional.ofNullable(response.error().errors()).orElse(List.of()).stream()
                    .map(error -> error.reason())
                    .filter(YouTubeErrorClassifier::hasText)
                    .forEach(reasons::add);
            return reasons;
        } catch (JacksonException e) {
            return List.of();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}

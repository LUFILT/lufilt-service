package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.round.application.exception.ExternalApiException;
import com.lufilt.pipeline.round.application.exception.ResourceUnavailableException;
import com.lufilt.pipeline.round.domain.ErrorClass;
import com.lufilt.pipeline.round.domain.Platform;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.ResponseSpec.ErrorHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * YouTube 4xx, 5xx 응답을 예외로 바꿈. 1. details[]의 ErrorInfo 사유 2. errors[] 사유 3. 상태 코드 순서로 판단.
 * 사유 표는 yml(lufilt.youtube.errors). 5xx는 스프링 표준 HttpServerErrorException(재시도 대상).
 * 쿼터는 시도 횟수를 아는 클라이언트가 채우므로 여기서는 0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class YouTubeErrorHandler implements ErrorHandler {

    private final JsonMapper json;
    private final YouTubeProperties properties;

    @Override
    public void handle(HttpRequest request, ClientHttpResponse response) throws IOException {
        HttpStatusCode statusCode = response.getStatusCode();
        int status = statusCode.value();
        String resource = resourceOf(request.getURI());
        byte[] body = bodyOf(response);
        List<String> reasons = reasonsOf(body);
        for (String reason : reasons) {
            ErrorClass errorClass = failClassOf(reason);
            if (errorClass != null) {
                throw new ExternalApiException(errorClass, Platform.YOUTUBE, resource, status, reason, 0);
            }
            if (properties.errors().skip().contains(reason)) {
                throw new ResourceUnavailableException(Platform.YOUTUBE, resource, status, reason, 0);
            }
        }
        String reason = reasons.isEmpty() ? null : reasons.getFirst();
        if (reason != null) {
            log.warn("YouTube 오류 사유가 표에 없어 상태 코드로 판단 resource={} status={} reason={}", resource, status, reason);
        }
        if (statusCode.is5xxServerError()) {
            throw HttpServerErrorException.create(statusCode, response.getStatusText(), response.getHeaders(), body,
                    StandardCharsets.UTF_8);
        }
        throw byStatus(resource, status, reason);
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

    /** 사유로 정하지 못한 4xx. 모르는 403은 키 문제로 보지 않고 그 리소스만 건너뜀 */
    private static RuntimeException byStatus(String resource, int status, String reason) {
        if (status == 403 || status == 404) {
            return new ResourceUnavailableException(Platform.YOUTUBE, resource, status, reason, 0);
        }
        ErrorClass errorClass = null;
        if (status == 400) {
            errorClass = ErrorClass.SCHEMA;
        } else if (status == 401) {
            errorClass = ErrorClass.AUTH;
        } else if (status == 429) {
            errorClass = ErrorClass.RATE_LIMIT;
        }
        return new ExternalApiException(errorClass, Platform.YOUTUBE, resource, status, reason, 0);
    }

    /** 요청 경로의 마지막 부분(videos, channels 등) */
    private static String resourceOf(URI uri) {
        String path = uri.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** 본문을 읽지 못하면 빈 배열 */
    private static byte[] bodyOf(ClientHttpResponse response) {
        try (InputStream in = response.getBody()) {
            return in.readAllBytes();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    /** ErrorInfo 사유를 앞에, errors[] 사유를 뒤에 둠. null, 빈 값은 뺌. 본문을 못 읽으면 빈 목록 */
    private List<String> reasonsOf(byte[] body) {
        if (body.length == 0) {
            return List.of();
        }
        try {
            YouTubeErrorResponse response = json.readValue(body, YouTubeErrorResponse.class);
            if (response == null || response.error() == null) {
                return List.of();
            }
            List<String> reasons = new ArrayList<>();
            if (response.error().details() != null) {
                response.error().details().stream()
                        .filter(YouTubeErrorResponse.Detail::isErrorInfo)
                        .map(YouTubeErrorResponse.Detail::reason)
                        .filter(YouTubeErrorHandler::hasText)
                        .forEach(reasons::add);
            }
            if (response.error().errors() != null) {
                response.error().errors().stream()
                        .map(YouTubeErrorResponse.Item::reason)
                        .filter(YouTubeErrorHandler::hasText)
                        .forEach(reasons::add);
            }
            return reasons;
        } catch (JacksonException e) {
            return List.of();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}

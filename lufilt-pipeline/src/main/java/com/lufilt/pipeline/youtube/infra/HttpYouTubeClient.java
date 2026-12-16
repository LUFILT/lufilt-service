package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.round.application.FetchResult;
import com.lufilt.pipeline.round.application.exception.ExternalApiException;
import com.lufilt.pipeline.round.application.exception.ResourceUnavailableException;
import com.lufilt.pipeline.round.domain.ErrorClass;
import com.lufilt.pipeline.round.domain.Platform;
import com.lufilt.pipeline.youtube.application.YouTubeClient;
import lombok.RequiredArgsConstructor;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * YouTubeClient 구현.
 * 쿼터는 모든 메서드가 시도 1번에 1(search.list는 따로 세는 하루 호출 수 + 실패한 시도도 셈)
 */
@Component
@RequiredArgsConstructor
public class HttpYouTubeClient implements YouTubeClient {
    /** videos.list의 chart 값. 인기 차트만 씀 */
    private static final String MOST_POPULAR = "mostPopular";
    /** id 파라미터 최대 개수(YouTube 제한) */
    private static final int MAX_IDS = 50;

    private final YouTubeApi api;
    private final YouTubeProperties properties;
    private final RetryTemplate youTubeRetryTemplate;
    private final JsonMapper json;
    private final Clock clock;

    @Override
    public FetchResult chartVideos(String regionCode, String categoryId, String pageToken) {
        YouTubeProperties.Request request = properties.request();
        return fetch("videos", () -> api.getChartVideos(request.chartPart(), MOST_POPULAR, regionCode, categoryId,
                request.maxResults(), pageToken));
    }

    @Override
    public FetchResult videos(List<String> videoIds, String part) {
        String ids = joinIds(videoIds);
        return fetch("videos", () -> api.getVideos(part, ids));
    }

    @Override
    public FetchResult channels(List<String> channelIds, String part) {
        String ids = joinIds(channelIds);
        return fetch("channels", () -> api.getChannels(part, ids));
    }

    @Override
    public FetchResult playlistItems(String playlistId, String pageToken) {
        YouTubeProperties.Request request = properties.request();
        return fetch("playlistItems", () -> api.getPlaylistItems(request.playlistItemsPart(), playlistId,
                request.maxResults(), pageToken));
    }

    @Override
    public FetchResult search(Map<String, String> query) {
        return fetch("search", () -> api.search(query));
    }

    /** 재시도 + 시도 횟수만큼 쿼터를 셈. 성공해도 YouTube 형식이 아니면 SCHEMA 실패 */
    private FetchResult fetch(String resource, Supplier<byte[]> call) {
        AtomicInteger attempts = new AtomicInteger();
        // RetryException이 담는 예외 순서에 기대지 않으려고 마지막 실패 기억
        AtomicReference<RuntimeException> lastFailure = new AtomicReference<>();
        byte[] body;
        try {
            body = youTubeRetryTemplate.execute(() -> {
                attempts.incrementAndGet();
                try {
                    return call.get();
                } catch (RuntimeException e) {
                    lastFailure.set(e);
                    throw e;
                }
            });
        } catch (RetryException e) {
            throw failureOf(resource, lastFailure.get(), attempts.get());
        }
        int quotaCost = attempts.get();
        if (!isValidBody(body)) {
            throw new ExternalApiException(ErrorClass.SCHEMA, Platform.YOUTUBE, resource, 200, "invalidBody", quotaCost);
        }
        return new FetchResult(body, Instant.now(clock), quotaCost);
    }

    /** 마지막 실패를 수집 실패로 바꿈. 재시도를 다 쓴 5xx와 연결 실패, 시간 초과는 SERVER */
    private static RuntimeException failureOf(String resource, RuntimeException failure, int quotaCost) {
        if (failure instanceof ExternalApiException e) {
            return e.withQuotaCost(quotaCost);
        }
        if (failure instanceof ResourceUnavailableException e) {
            return e.withQuotaCost(quotaCost);
        }
        if (failure instanceof HttpServerErrorException e) {
            return new ExternalApiException(ErrorClass.SERVER, Platform.YOUTUBE, resource,
                    e.getStatusCode().value(), null, quotaCost);
        }
        if (failure instanceof ResourceAccessException) {
            return new ExternalApiException(ErrorClass.SERVER, Platform.YOUTUBE, resource, 0, null, quotaCost);
        }
        return failure;
    }

    /** YouTube 성공 응답은 kind 필드가 있는 JSON 객체 */
    private boolean isValidBody(byte[] body) {
        if (body == null || body.length == 0) {
            return false;
        }
        try {
            JsonNode node = json.readTree(body);
            return node.isObject() && node.has("kind");
        } catch (JacksonException e) {
            return false;
        }
    }

    private static String joinIds(List<String> ids) {
        if (ids.isEmpty() || ids.size() > MAX_IDS) {
            throw new IllegalArgumentException("id는 1~" + MAX_IDS + "개: " + ids.size());
        }
        return String.join(",", ids);
    }
}
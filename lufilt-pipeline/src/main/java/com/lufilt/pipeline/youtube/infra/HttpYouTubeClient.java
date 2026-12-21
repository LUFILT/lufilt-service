package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.quota.application.QuotaService;
import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.application.FetchOutcome;
import com.lufilt.pipeline.collection.application.FetchResult;
import com.lufilt.pipeline.collection.application.FetchSkipped;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import com.lufilt.pipeline.youtube.application.YouTubeClient;
import lombok.RequiredArgsConstructor;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * YouTubeClient 구현.
 * 쿼터는 모든 메서드가 시도 1번에 1(search.list는 따로 세는 하루 호출 수 + 실패한 시도도 셈)
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NEVER)   // 트랜잭션 안에서 외부 API를 부르면 바로 실패(프로젝트 규칙)
public class HttpYouTubeClient implements YouTubeClient {
    /** videos.list의 chart 값. 인기 차트만 씀 */
    private static final String MOST_POPULAR = "mostPopular";
    /** id 파라미터 최대 개수(YouTube 제한) */
    private static final int MAX_IDS = 50;
    private static final String CATEGORY_PART = "snippet";

    private final YouTubeApi api;
    private final YouTubeProperties properties;
    private final RetryTemplate youTubeRetryTemplate;
    private final YouTubeErrorClassifier errorClassifier;
    private final QuotaService quota;
    private final Clock clock;

    @Override
    public FetchOutcome chartVideos(String regionCode, String categoryId, String pageToken) {
        return callWithRetry("videos", QuotaType.GENERAL, () -> api.getChartVideos(properties.request().chartPart(), MOST_POPULAR,
                regionCode, categoryId, properties.request().maxResults(), pageToken));
    }

    @Override
    public FetchOutcome videos(List<String> videoIds, String part) {
        String ids = joinIds(videoIds);
        return callWithRetry("videos", QuotaType.GENERAL, () -> api.getVideos(part, ids));
    }

    @Override
    public FetchOutcome channels(List<String> channelIds, String part) {
        String ids = joinIds(channelIds);
        return callWithRetry("channels", QuotaType.GENERAL, () -> api.getChannels(part, ids));
    }

    @Override
    public FetchOutcome playlistItems(String playlistId, String pageToken) {
        return callWithRetry("playlistItems", QuotaType.GENERAL, () -> api.getPlaylistItems(properties.request().playlistItemsPart(),
                playlistId, properties.request().maxResults(), pageToken));
    }

    @Override
    public FetchOutcome search(Map<String, String> query) {
        return callWithRetry("search", QuotaType.SEARCH, () -> api.search(query));
    }

    @Override
    public FetchOutcome videoCategories(String regionCode) {
        return callWithRetry("videoCategories", QuotaType.GENERAL, () -> api.getVideoCategories(CATEGORY_PART, regionCode));
    }

    /** 재시도 + 시도 횟수만큼 쿼터를 셈 */
    private FetchOutcome callWithRetry(String resource, QuotaType quotaType, Supplier<byte[]> call) {
        Instant calledAt = clock.instant();
        AtomicInteger attempts = new AtomicInteger();
        byte[] body;
        try {
            body = youTubeRetryTemplate.execute(() -> quota.execute(Platform.YOUTUBE, quotaType, resource, () -> {
                attempts.incrementAndGet();
                return call.get();
            }));
        } catch (RetryException e) {
            // cause는 마지막 시도의 예외(RetryTemplate 문서). 재시도 대상이 아닌 4xx와 QUOTA도 첫 시도 뒤 여기로 옴
            return skippedOrThrow(resource, quotaType, calledAt, e.getCause(), attempts.get());
        }
        // 본문 형식은 응답을 해석하는 쪽이 한 번만 확인함(해석기마다 응답 타입이 다름)
        return new FetchResult(body, Instant.now(clock), attempts.get());
    }

    /** 건너뛸 오류면 FetchSkipped를 돌려주고, 아니면 수집 실패를 던짐. 연결 실패, 시간 초과는 SERVER(status 0) */
    private FetchSkipped skippedOrThrow(String resource, QuotaType quotaType, Instant calledAt,
                                        Throwable failure, int quotaCost) {
        if (failure instanceof RestClientResponseException e) {
            try {
                return errorClassifier.skippedOrThrow(resource, e.getStatusCode().value(),
                        e.getResponseBodyAsByteArray(), quotaCost);
            } catch (ExternalApiException classified) {
                if (classified.errorClass() == ErrorClass.QUOTA) {
                    quota.exhaust(Platform.YOUTUBE, quotaType, calledAt);
                }
                throw classified;
            }
        }
        if (failure instanceof ResourceAccessException) {
            throw new ExternalApiException(ErrorClass.SERVER, Platform.YOUTUBE, resource, 0, null, quotaCost);
        }
        if (failure instanceof RuntimeException e) {
            throw e;
        }
        throw new IllegalStateException(failure);
    }


    private static String joinIds(List<String> ids) {
        if (ids.isEmpty() || ids.size() > MAX_IDS) {
            throw new IllegalArgumentException("id는 1~" + MAX_IDS + "개: " + ids.size());
        }
        return String.join(",", ids);
    }
}
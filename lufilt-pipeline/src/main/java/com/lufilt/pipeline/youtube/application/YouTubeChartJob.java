package com.lufilt.pipeline.youtube.application;

import com.lufilt.pipeline.collection.application.FetchOutcome;
import com.lufilt.pipeline.collection.application.FetchResult;
import com.lufilt.pipeline.collection.application.FetchSkipped;
import com.lufilt.pipeline.messaging.application.CollectedEventPublisher;
import com.lufilt.pipeline.messaging.application.PipelineTopics;
import com.lufilt.pipeline.raw.application.RawPayloadService;
import com.lufilt.pipeline.round.application.*;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.CollectionJob;
import com.lufilt.pipeline.collection.domain.Platform;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** 유튭 인기 차트 수집 (15분마다), video.list 1페이지만 수집  */
@Slf4j
@Component
@RequiredArgsConstructor
public class YouTubeChartJob implements RoundCollectionJob {

    private static final String REGION = "KR";
    private static final int FIRST_RANK = 1;

    private final YouTubeClient client;
    private final YouTubePageParser parser;
    private final RawPayloadService rawPayloads;
    private final CollectedEventPublisher publisher;
    private final YouTubeChartCategoryService chartCategories;

    @Override
    public Platform platform() {
        return Platform.YOUTUBE;
    }

    @Override
    public CollectionJob job() {
        return CollectionJob.CHART;
    }

    @Override
    public Result collect(JobContext context) {
        List<String> categoryIds = chartCategories.forDay(REGION, context.quotaDay());
        if (categoryIds.isEmpty()) {
            throw new IllegalStateException("차트 카테고리가 없음 regionCode=" + REGION);
        }

        int collectedCount = 0;
        int skippedCount = 0;
        int failedCount = 0;
        ExternalApiException lastFailure = null;

        for (int i = 0; i < categoryIds.size(); i++) {
            String categoryId = categoryIds.get(i);
            int pageNo = i + 1;
            try {
                FetchOutcome outcome = client.chartVideos(REGION, categoryId, null);
                switch (outcome) {
                    case FetchResult result -> {
                        save(context, result, pageNo);
                        collectedCount++;
                    }
                    case FetchSkipped skipped -> {
                        skip(context, categoryId, skipped);
                        skippedCount++;
                    }
                    case null -> throw new IllegalStateException(
                            "YouTubeClient가 결과 없이 돌아옴 categoryId=" + categoryId);
                }
            } catch (ExternalApiException e) {
                context.addQuotaCost(e.getQuotaCost());
                if (e.stopsJob()) {
                    throw e;
                }
                log.warn("차트 카테고리 실패, 다음 카테고리로 계속 categoryId={} errorClass={} reason={}",
                        categoryId, e.errorClass(), e.getReason(), e);
                failedCount++;
                lastFailure = e;
            }
        }

        log.info("차트 수집 끝 collected={} skipped={} failed={}", collectedCount, skippedCount, failedCount);
        if (collectedCount == 0 && lastFailure != null) {
            throw lastFailure;
        }
        if (failedCount > 0) {
            return Result.PARTIAL;
        }
        return Result.SUCCEEDED;
    }

    private void skip(JobContext context, String categoryId, FetchSkipped skipped) {
        log.info("차트 건너뜀 categoryId={} status={} reason={}", categoryId, skipped.status(), skipped.reason());
        context.addQuotaCost(skipped.quotaCost());
    }

    private void save(JobContext context, FetchResult result, int pageNo) {
        YouTubePage page = parser.parse(result, FIRST_RANK, null);
        context.addPage(page.items().size(), result.quotaCost());
        UUID payloadId = rawPayloads.store(context.runId(), pageNo, Platform.YOUTUBE, result, page.items().size());
        try {
            CompletableFuture.allOf(
                    publisher.publish(PipelineTopics.ITEM_COLLECTED, page.items()),
                    publisher.publish(PipelineTopics.VIDEO_STATS_POLLED, page.stats())
            ).join();
        } catch (CompletionException e) {
            throw new IllegalStateException("차트 발행 실행로 원본은 stored로 남음 runId=%s pageNo=%d payloadId=%s"
                    .formatted(context.runId(), pageNo, payloadId), e.getCause());
        }
        rawPayloads.markPublished(payloadId);
    }

}


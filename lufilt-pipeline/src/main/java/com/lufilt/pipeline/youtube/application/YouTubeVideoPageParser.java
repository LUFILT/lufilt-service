package com.lufilt.pipeline.youtube.application;

import com.lufilt.messaging.event.EventEnvelope;
import com.lufilt.messaging.event.KafkaTopics;
import com.lufilt.pipeline.messaging.application.ItemCollectedEvent;
import com.lufilt.pipeline.messaging.application.PipelineTopics;
import com.lufilt.pipeline.messaging.application.VideoStatsPolledEvent;
import com.lufilt.pipeline.round.application.FetchResult;
import com.lufilt.pipeline.round.application.exception.ExternalApiException;
import com.lufilt.pipeline.round.domain.ErrorClass;
import com.lufilt.pipeline.round.domain.Platform;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * videos.list 응답을 발행할 봉투로 바꿈. 값은 옮기기만 함(자르기, 해시태그, 광고 판정은 정제).
 * eventId는 다시 발행해도 같게 토픽:platform:externalId:collectedAt으로 만듦(#34)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class YouTubeVideoPageParser {

    private static final String WATCH_URL = "https://www.youtube.com/watch?v=";
    /** videos.list 성공 응답의 kind */
    private static final String VIDEO_LIST_KIND = "youtube#videoListResponse";

    private final JsonMapper json;

    /**
     * @param firstRank      차트면 이 페이지 첫 순위(1부터), 차트가 아니면 null
     * @param backfillBefore 새 채널 첫 업로드 목록이면 채널 선정 시각(그 전에 게시된 영상이 backfill), 아니면 null
     */
    public YouTubeVideoPage parse(FetchResult page, Integer firstRank, Instant backfillBefore) {
        YouTubeVideoListResponse response = read(page);
        Instant collectedAt = page.collectedAt();
        List<EventEnvelope<ItemCollectedEvent>> items = new ArrayList<>();
        List<EventEnvelope<VideoStatsPolledEvent>> stats = new ArrayList<>();
        int position = 0;   // 응답 안 순서(1부터). 건너뛴 항목도 세서 차트 순위가 당겨지지 않음
        for (YouTubeVideoResponse video : Optional.ofNullable(response.items()).orElse(List.of())) {
            position++;
            if (!video.isComplete()) {
                log.warn("YouTube 영상 항목에 id나 snippet이 없어 건너뜀 position={}", position);
                continue;
            }
            items.add(itemCollected(video, collectedAt, backfillBefore));
            stats.add(statsPolled(video, collectedAt, chartRank(firstRank, position)));
        }
        return new YouTubeVideoPage(items, stats, response.nextPageToken());
    }

    /** occurredAt은 게시 시각(설계 1.4 시각 표) */
    private static EventEnvelope<ItemCollectedEvent> itemCollected(YouTubeVideoResponse video, Instant collectedAt,
                                                                   Instant backfillBefore) {
        Instant publishedAt = video.snippet().publishedAt();
        Boolean paid = Optional.ofNullable(video.paidProductPlacementDetails())
                .map(details -> details.hasPaidProductPlacement()).orElse(null);
        // caption, mediaType은 YouTube에 없어 넣지 않음(null)
        ItemCollectedEvent event = ItemCollectedEvent.builder()
                .platform(Platform.YOUTUBE)
                .externalId(video.id())
                .collectedAt(collectedAt)
                .url(WATCH_URL + video.id())
                .title(video.snippet().title())
                .description(video.snippet().description())
                .channelId(video.snippet().channelId())
                .channelTitle(video.snippet().channelTitle())
                .categoryId(video.snippet().categoryId())
                .hasPaidProductPlacement(paid)
                .likeCount(likeCount(video))
                .commentCount(commentCount(video))
                .backfill(isBackfill(publishedAt, backfillBefore))
                .build();
        return envelope(PipelineTopics.ITEM_COLLECTED, video.id(), collectedAt, occurredAt(publishedAt, collectedAt),
                event);
    }

    /** occurredAt은 수집 시각(설계 1.4 시각 표) */
    private static EventEnvelope<VideoStatsPolledEvent> statsPolled(YouTubeVideoResponse video, Instant collectedAt,
                                                                    Integer chartRank) {
        VideoStatsPolledEvent event = VideoStatsPolledEvent.builder()
                .platform(Platform.YOUTUBE)
                .externalId(video.id())
                .collectedAt(collectedAt)
                .categoryId(video.snippet().categoryId())
                .chartRank(chartRank)
                .viewCount(viewCount(video))
                .likeCount(likeCount(video))
                .commentCount(commentCount(video))
                .build();
        return envelope(PipelineTopics.VIDEO_STATS_POLLED, video.id(), collectedAt, collectedAt, event);
    }

    /** statistics part를 받지 못했거나 숨김이면 null(0으로 채우지 않음) */
    private static Long viewCount(YouTubeVideoResponse video) {
        return Optional.ofNullable(video.statistics()).map(statistics -> statistics.viewCount()).orElse(null);
    }

    private static Long likeCount(YouTubeVideoResponse video) {
        return Optional.ofNullable(video.statistics()).map(statistics -> statistics.likeCount()).orElse(null);
    }

    private static Long commentCount(YouTubeVideoResponse video) {
        return Optional.ofNullable(video.statistics()).map(statistics -> statistics.commentCount()).orElse(null);
    }

    /** 차트가 아니면 null */
    private static Integer chartRank(Integer firstRank, int position) {
        if (firstRank == null) {
            return null;
        }
        return firstRank + position - 1;
    }

    /** 새 채널 첫 업로드 목록에서 채널 선정 전에 게시된 영상이면 true */
    private static boolean isBackfill(Instant publishedAt, Instant backfillBefore) {
        if (publishedAt == null || backfillBefore == null) {
            return false;
        }
        return publishedAt.isBefore(backfillBefore);
    }

    /** YouTube는 게시 시각을 항상 주지만 없으면 수집 시각 */
    private static Instant occurredAt(Instant publishedAt, Instant collectedAt) {
        if (publishedAt == null) {
            return collectedAt;
        }
        return publishedAt;
    }

    /** type은 토픽 이름과 같게 둠 */
    private static <T> EventEnvelope<T> envelope(KafkaTopics.Topic topic, String externalId, Instant collectedAt,
                                                 Instant occurredAt, T data) {
        String name = topic.name() + ":" + Platform.YOUTUBE + ":" + externalId + ":" + collectedAt;
        UUID eventId = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        return new EventEnvelope<>(eventId, topic.name(), occurredAt, data);
    }

    /** 영상 목록 응답이 아니면(읽지 못하거나 kind가 다름) SCHEMA 실패. 본문 형식 확인은 여기 한 곳에서만 함 */
    private YouTubeVideoListResponse read(FetchResult page) {
        YouTubeVideoListResponse response;
        try {
            response = json.readValue(page.body(), YouTubeVideoListResponse.class);
        } catch (JacksonException e) {
            throw schemaFailure("unreadableBody", page);
        }
        if (response == null || !VIDEO_LIST_KIND.equals(response.kind())) {
            throw schemaFailure("unexpectedKind", page);
        }
        return response;
    }

    private static ExternalApiException schemaFailure(String reason, FetchResult page) {
        return new ExternalApiException(ErrorClass.SCHEMA, Platform.YOUTUBE, "videos", 200, reason, page.quotaCost());
    }
}

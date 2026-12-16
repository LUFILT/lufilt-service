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
        for (YouTubeVideoResponse video : response.items()) {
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
        ItemCollectedEvent event = new ItemCollectedEvent(Platform.YOUTUBE, video.id(), collectedAt,
                WATCH_URL + video.id(),
                video.snippet().title(), video.snippet().description(), null,
                video.snippet().channelId(), video.snippet().channelTitle(), video.snippet().categoryId(),
                video.paidProductPlacementDetails().hasPaidProductPlacement(), null,
                video.statistics().likeCount(), video.statistics().commentCount(),
                isBackfill(publishedAt, backfillBefore));
        return envelope(PipelineTopics.ITEM_COLLECTED, video.id(), collectedAt, occurredAt(publishedAt, collectedAt),
                event);
    }

    /** occurredAt은 수집 시각(설계 1.4 시각 표) */
    private static EventEnvelope<VideoStatsPolledEvent> statsPolled(YouTubeVideoResponse video, Instant collectedAt,
                                                                    Integer chartRank) {
        VideoStatsPolledEvent event = new VideoStatsPolledEvent(Platform.YOUTUBE, video.id(), collectedAt,
                video.snippet().categoryId(), chartRank,
                video.statistics().viewCount(), video.statistics().likeCount(), video.statistics().commentCount());
        return envelope(PipelineTopics.VIDEO_STATS_POLLED, video.id(), collectedAt, collectedAt, event);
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

    /** 클라이언트가 kind는 확인했지만 영상 목록 형식으로 읽지 못하면 SCHEMA 실패 */
    private YouTubeVideoListResponse read(FetchResult page) {
        try {
            return json.readValue(page.body(), YouTubeVideoListResponse.class);
        } catch (JacksonException e) {
            throw new ExternalApiException(ErrorClass.SCHEMA, Platform.YOUTUBE, "videos", 200, "unreadableBody",
                    page.quotaCost());
        }
    }
}

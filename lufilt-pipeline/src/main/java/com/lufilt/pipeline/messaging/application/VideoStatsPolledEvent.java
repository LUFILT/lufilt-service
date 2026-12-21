package com.lufilt.pipeline.messaging.application;

import com.lufilt.pipeline.collection.domain.Platform;
import lombok.Builder;

import java.time.Instant;

/**
 * collection.video-stats-polled.v1의 data(YouTube만)
 */
@Builder
public record VideoStatsPolledEvent(Platform platform, String externalId, Instant collectedAt, String categoryId,
                                    Integer chartRank, Long viewCount, Long likeCount, Long commentCount) implements CollectedEvent {}
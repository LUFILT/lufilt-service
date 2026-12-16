package com.lufilt.pipeline.messaging.application;

import com.lufilt.pipeline.round.domain.Platform;

import java.time.Instant;

/**
 * collection.item-collected.v1의 data (원본)
 */
public record ItemCollectedEvent(Platform platform, String externalId, Instant collectedAt, String url,
                                 String title, String description, String caption,
                                 String channelId, String channelTitle, String categoryId,
                                 Boolean hasPaidProductPlacement, String mediaType,
                                 Long likeCount, Long commentCount, boolean backfill)
        implements CollectedEvent {
}
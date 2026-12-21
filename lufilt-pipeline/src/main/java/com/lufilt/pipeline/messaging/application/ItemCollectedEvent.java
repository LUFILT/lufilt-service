package com.lufilt.pipeline.messaging.application;

import com.lufilt.pipeline.collection.domain.Platform;
import lombok.Builder;

import java.time.Instant;

/**
 * collection.item-collected.v1의 data (원본). 빌더로 만들고, 넣지 않은 필드는 null
 */
@Builder
public record ItemCollectedEvent(Platform platform, String externalId, Instant collectedAt, String url,
                                 String title, String description, String caption,
                                 String channelId, String channelTitle, String categoryId,
                                 Boolean hasPaidProductPlacement, String mediaType,
                                 Long likeCount, Long commentCount, boolean backfill) implements CollectedEvent {}
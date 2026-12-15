package com.lufilt.messaging.outbox;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 발행기가 선점한 outbox 행 */
public record OutboxRow(UUID eventId, String topic, String messageKey, String payload, OffsetDateTime createdAt) {
}

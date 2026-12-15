package com.lufilt.messaging.outbox.repository;

import com.lufilt.messaging.outbox.OutboxRow;

import java.util.UUID;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * outbox_event 저장소
 */
public interface OutboxRepository {

    /** outbox_event가 있는 서비스 스키마 */
    String schema();

    /** 이벤트 행을 넣고 event_id를 돌려줌. 호출한 쪽 트랜잭션에 참여 */
    UUID insert(String topic, String key, String type, Instant occurredAt, String dataJson);

    /** 커밋되면 발행기를 깨우는 알림(롤백되면 사라짐) */
    void notifyPublisher();

    /** 미발행이고 선점 기한이 지난 행을 limit개까지 선점 */
    List<OutboxRow> claim(String instanceId, Duration lease, int limit);

    /** 누가 선점했든 발행 완료로 기록 */
    void markPublished(UUID eventId);

    /** 내가 선점한 행 하나의 선점을 풂 */
    void release(UUID eventId, String instanceId);

    /** 내가 선점한 미발행 행의 선점을 모두 풂. 푼 행 수를 돌려줌 */
    int releaseAll(String instanceId);
}
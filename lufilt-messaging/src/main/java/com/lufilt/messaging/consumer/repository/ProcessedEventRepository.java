package com.lufilt.messaging.consumer.repository;

import java.util.UUID;

/**
 * processed_event 저장소
 */
public interface ProcessedEventRepository {

    /**
     * 처음 받은 이벤트면 처리 기록을 남기고 true, 이미 기록이 있으면 false.
     * transaction 처리됨
     */
    boolean markProcessed(String consumeGroup, UUID eventId);
}

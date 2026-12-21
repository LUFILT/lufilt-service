package com.lufilt.pipeline.raw.application;

import java.time.Instant;
import java.util.UUID;

/**
 * collection.raw_payload: 트랜잭션 밖에서 부르면 문장마다 실행됨
 */
public interface RawPayloadRepository {
    /**
     * pending -> payload_id
     */
    UUID insertPending(UUID uuid, int pageNo, String objectKey, String sha256,
                       int itemCount, Instant collectedAt, Instant expiresAt);

    /** pending -> stored */
    void markStored(UUID payloadId);

    /** STORED → PUBLISHED. 페이지 항목이 모두 브로커 ACK를 받은 뒤 부름 */
    void markPublished(UUID payloadId, Instant publishedAt);

    /** 아직 발행 안끝난 작업(PENDING, STORED) */
    int countUnpublished(Instant roundAt);
}

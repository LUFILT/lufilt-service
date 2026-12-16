package com.lufilt.pipeline.raw.application;

import java.time.Instant;
import java.util.UUID;

/**
 * collection.raw_payload: 트랜잭션 밖에서 부르면 문장마다 실행됨
 */
public interface RawPayloadRepository {
    /**
     * pending -> payload_id
     * @param uuid
     * @param pageNo
     * @param objectKey
     * @param sha256
     * @param itemCount
     * @param collectedAt
     * @param expiresAt
     * @return
     */
    UUID insertPending(UUID uuid, int pageNo, String objectKey, String sha256,
                       int itemCount, Instant collectedAt, Instant expiresAt);

    /** pending -> stored */
    void markStored(UUID payloadId);

}

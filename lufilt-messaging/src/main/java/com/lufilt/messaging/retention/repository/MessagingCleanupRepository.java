package com.lufilt.messaging.retention.repository;

import java.time.Duration;
import java.util.List;

/**
 * 보관 기한이 지난 outbox, 소비 기록 삭제
*/
public interface MessagingCleanupRepository {
    /** outbox_event, processed_event가 있는 서비스 스키마 */
    String schema();

    /** 발행하고 3일 지난 outbox 행을 limit건까지 지우고 지운 건수를 돌려줌(자동 커밋) */
    int deleteExpiredOutbox(Duration age, int limit);

    /** processed_event에 기록이 있는 컨슈머 그룹 */
    List<String> consumerGroups();

    /** 해당 그룹의 7일 지난 소비 기록을 limit건까지 지우고 지운 건수를 돌려줌(자동 커밋) */
    int deleteExpiredProcessed(String consumerGroup, Duration age, int limit);
}

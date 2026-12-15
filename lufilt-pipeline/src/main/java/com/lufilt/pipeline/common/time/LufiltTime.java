package com.lufilt.pipeline.common.time;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.TimeZone;

/**
 * 시간대. 시각은 UTC로 통일하고(JVM 기본 시간대, DB 세션, 로그), 업무 시간대(KST)는 이 상수로만 쓴다.
 * 설계: 회차, 일 집계, 날짜는 KST 기준, API 응답 시각은 +09:00(docs/design/api-1-2-common-errors.md)
 */
public final class LufiltTime {

    /** 업무 시간대 ID. {@code @Scheduled(cron = ..., zone = BUSINESS_ZONE_ID)}처럼 어노테이션에 씀 */
    public static final String BUSINESS_ZONE_ID = "Asia/Seoul";
    public static final ZoneId BUSINESS_ZONE = ZoneId.of(BUSINESS_ZONE_ID);

    private LufiltTime() {
    }

    /**
     * JVM 기본 시간대를 UTC로 고정. 서비스 main()에서 SpringApplication.run 전에 부름.
     * pgjdbc가 이 값으로 DB 세션 시간대를 정하므로 DB 세션도 UTC가 됨
     */
    public static void useUtcAsDefault() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
    }
}

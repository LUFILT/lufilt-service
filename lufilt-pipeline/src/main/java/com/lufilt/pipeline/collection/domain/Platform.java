package com.lufilt.pipeline.collection.domain;

import com.lufilt.pipeline.time.LufiltTime;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** 수집 플랫폼(V1 ck_run_platform). 쿼터 일자 시간대는 플랫폼마다 다름 */
public enum Platform {

    /**
     * search.list를 뺀 메서드의 하루 한도가 태평양 시간 자정에 초기화(서머타임 반영)
     * */
    YOUTUBE(ZoneId.of("America/Los_Angeles"), ChronoUnit.DAYS),
    INSTAGRAM(LufiltTime.BUSINESS_ZONE, ChronoUnit.HOURS),
    NAVER(LufiltTime.BUSINESS_ZONE, ChronoUnit.DAYS);

    private final ZoneId quotaZone;
    private final ChronoUnit quotaWindow;
    Platform(ZoneId quotaZone, ChronoUnit quotaWindow) {
        this.quotaZone = quotaZone;
        this.quotaWindow = quotaWindow;
    }

    /** collection_run.quota_day */
    public LocalDate quotaDay(Instant instant) {
        return LocalDate.ofInstant(instant, quotaZone);
    }

    public Instant quotaWindowStart(Instant instant) {
        if (quotaWindow == ChronoUnit.HOURS) {
            return instant.truncatedTo(ChronoUnit.HOURS);
        }
        return quotaDay(instant).atStartOfDay(quotaZone).toInstant();
    }

}

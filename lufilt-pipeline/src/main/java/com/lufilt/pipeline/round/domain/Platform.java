package com.lufilt.pipeline.round.domain;

import com.lufilt.pipeline.common.time.LufiltTime;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** 수집 플랫폼(V1 ck_run_platform). 쿼터 일자 시간대는 플랫폼마다 다름 */
public enum Platform {

    /** search.list를 뺀 메서드의 하루 한도가 태평양 시간 자정에 초기화(서머타임 반영) */
    YOUTUBE(ZoneId.of("America/Los_Angeles")),
    /** 하루 쿼터는 없음(예약 기간 1시간). 집계용으로 KST 날짜 */
    INSTAGRAM(LufiltTime.BUSINESS_ZONE),
    /** 검색어 트렌드 한도는 월 단위(NAVER API HUB). 날짜는 KST */
    NAVER(LufiltTime.BUSINESS_ZONE);

    private final ZoneId quotaZone;

    Platform(ZoneId quotaZone) {
        this.quotaZone = quotaZone;
    }

    /** collection_run.quota_day */
    public LocalDate quotaDay(Instant instant) {
        return LocalDate.ofInstant(instant, quotaZone);
    }
}

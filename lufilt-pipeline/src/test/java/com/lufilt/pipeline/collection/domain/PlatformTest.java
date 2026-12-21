package com.lufilt.pipeline.collection.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformTest {

    @ParameterizedTest
    @CsvSource({
            // 겨울(PST, -08:00): 08:00Z가 자정
            "YOUTUBE,   2026-12-02T07:59:59Z, 2026-12-01",
            "YOUTUBE,   2026-12-02T08:00:00Z, 2026-12-02",
            // 여름(PDT, -07:00): 07:00Z가 자정. 고정 -08:00이면 07-01 07:30Z를 06-30으로 잘못 셈
            "YOUTUBE,   2026-07-01T07:30:00Z, 2026-07-01",
            "YOUTUBE,   2026-07-01T06:59:59Z, 2026-06-30",
            // KST 날짜
            "INSTAGRAM, 2026-12-02T14:59:59Z, 2026-12-02",
            "INSTAGRAM, 2026-12-02T15:00:00Z, 2026-12-03",
            "NAVER,     2026-12-02T15:00:00Z, 2026-12-03",
    })
    void 쿼터_일자(Platform platform, Instant at, LocalDate expected) {
        assertThat(platform.quotaDay(at)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            // YouTube 겨울(PST): 자정은 08:00Z. 자정 1초 전은 전날 기간
            "YOUTUBE,   2026-12-02T07:59:59Z, 2026-12-01T08:00:00Z",
            "YOUTUBE,   2026-12-02T08:00:00Z, 2026-12-02T08:00:00Z",
            // YouTube 여름(PDT): 자정은 07:00Z
            "YOUTUBE,   2026-07-01T07:30:00Z, 2026-07-01T07:00:00Z",
            // 서머타임이 시작하는 날(3/8): 새벽 2시에 바뀌므로 그날 자정은 아직 PST(08:00Z)
            "YOUTUBE,   2026-03-08T12:00:00Z, 2026-03-08T08:00:00Z",
            // Instagram: 정시 단위
            "INSTAGRAM, 2026-12-02T14:59:59Z, 2026-12-02T14:00:00Z",
            "INSTAGRAM, 2026-12-02T15:00:00Z, 2026-12-02T15:00:00Z",
            // NAVER: KST 자정은 전날 15:00Z
            "NAVER,     2026-12-02T14:59:59Z, 2026-12-01T15:00:00Z",
            "NAVER,     2026-12-02T15:00:00Z, 2026-12-02T15:00:00Z",
    })
    void 쿼터_기간_시작(Platform platform, Instant at, Instant expected) {
        assertThat(platform.quotaWindowStart(at)).isEqualTo(expected);
    }
}
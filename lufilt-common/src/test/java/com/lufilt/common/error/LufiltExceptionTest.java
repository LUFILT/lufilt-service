package com.lufilt.common.error;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LufiltExceptionTest {

    @Test
    void 코드만_주면_메시지는_코드_이름() {
        var e = new LufiltException(ErrorCode.NOT_FOUND);

        assertEquals(ErrorCode.NOT_FOUND, e.errorCode());
        assertEquals("NOT_FOUND", e.getMessage());
        assertTrue(e.upstreamReason().isEmpty());
    }

    @Test
    void detail과_원인을_담는다() {
        var cause = new IllegalStateException("x");
        var e = new LufiltException(ErrorCode.EDIT_CONFLICT, "버전이 다름", cause);

        assertEquals("버전이 다름", e.getMessage());
        assertSame(cause, e.getCause());
    }

    @Test
    void UPSTREAM_UNAVAILABLE은_reasonCode가_필요하다() {
        assertThrows(IllegalArgumentException.class,
                () -> new LufiltException(ErrorCode.UPSTREAM_UNAVAILABLE, "장애"));
    }

    @Test
    void upstreamUnavailable은_reasonCode를_담는다() {
        var e = LufiltException.upstreamUnavailable(UpstreamReason.DB_BUSY, "혼잡", null);

        assertEquals(ErrorCode.UPSTREAM_UNAVAILABLE, e.errorCode());
        assertEquals(UpstreamReason.DB_BUSY, e.upstreamReason().orElseThrow());
    }

    @Test
    void 코드별_HTTP_상태는_4xx_또는_5xx() {
        assertTrue(Arrays.stream(ErrorCode.values())
                .allMatch(c -> c.httpStatus() >= 400 && c.httpStatus() < 600));
        assertEquals(429, ErrorCode.RATE_LIMITED.httpStatus());
        assertEquals(503, ErrorCode.UPSTREAM_UNAVAILABLE.httpStatus());
    }
}

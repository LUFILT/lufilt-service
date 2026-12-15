package com.lufilt.api.common.error;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class LufiltExceptionTest {

    @Test
    void 코드만_주면_메시지는_코드_이름() {
        var e = new LufiltException(ErrorCode.NOT_FOUND);

        assertThat(e.errorCode()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(e).hasMessage("NOT_FOUND");
        assertThat(e.upstreamReason()).isEmpty();
    }

    @Test
    void UPSTREAM_UNAVAILABLE은_reasonCode가_필요하다() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new LufiltException(ErrorCode.UPSTREAM_UNAVAILABLE, "장애"));
    }

    @Test
    void 코드별_HTTP_상태는_4xx_또는_5xx() {
        assertThat(ErrorCode.values()).extracting(ErrorCode::httpStatus).allSatisfy(s -> assertThat(s).isBetween(400, 599));
        assertThat(ErrorCode.RATE_LIMITED.httpStatus()).isEqualTo(429);
        assertThat(ErrorCode.UPSTREAM_UNAVAILABLE.httpStatus()).isEqualTo(503);
    }
}

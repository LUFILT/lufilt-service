package com.lufilt.api.common.error;

import java.util.Objects;
import java.util.Optional;

/**
 * 오류 코드를 담은 예외. API는 이 예외를 RFC 9457 Problem Details + code 필드로 바꿔 응답한다.
 * detail은 응답 본문에 나가므로 비밀값이나 내부 정보를 넣지 않는다.
 */
public class LufiltException extends RuntimeException {

    private final ErrorCode errorCode;
    private final UpstreamReason upstreamReason;

    public LufiltException(ErrorCode errorCode) {
        this(errorCode, null, null, null);
    }

    public LufiltException(ErrorCode errorCode, String detail) {
        this(errorCode, detail, null, null);
    }

    public LufiltException(ErrorCode errorCode, String detail, Throwable cause) {
        this(errorCode, detail, null, cause);
    }

    private LufiltException(ErrorCode errorCode, String detail, UpstreamReason upstreamReason, Throwable cause) {
        super(detail != null ? detail : Objects.requireNonNull(errorCode, "errorCode").name(), cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
        if (errorCode == ErrorCode.UPSTREAM_UNAVAILABLE && upstreamReason == null) {
            throw new IllegalArgumentException("UPSTREAM_UNAVAILABLE에는 upstreamReason이 필요함");
        }
        this.upstreamReason = upstreamReason;
    }

    /** 503 UPSTREAM_UNAVAILABLE. reasonCode가 꼭 있어야 해서 이 메서드로만 만든다. */
    public static LufiltException upstreamUnavailable(UpstreamReason reason, String detail, Throwable cause) {
        return new LufiltException(ErrorCode.UPSTREAM_UNAVAILABLE, detail, Objects.requireNonNull(reason, "reason"), cause);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public Optional<UpstreamReason> upstreamReason() {
        return Optional.ofNullable(upstreamReason);
    }
}

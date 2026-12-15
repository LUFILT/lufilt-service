package com.lufilt.api.common.error;

/**
 * {@link ErrorCode#UPSTREAM_UNAVAILABLE}의 원인. 응답의 {@code reasonCode} 필드에 이름이 그대로 나간다.
 */
public enum UpstreamReason {
    LLM_UNAVAILABLE,
    DB_UNAVAILABLE,
    DB_BUSY,
    SOURCE_DELAYED
}

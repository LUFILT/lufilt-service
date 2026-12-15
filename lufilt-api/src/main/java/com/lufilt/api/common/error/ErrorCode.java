package com.lufilt.api.common.error;

/**
 * API 오류 코드와 HTTP 상태. 응답의 {@code code} 필드에 이름이 그대로 나간다.
 * 설계: docs/design/api-1-2-common-errors.md (2. 에러 코드)
 */
public enum ErrorCode {

    VALIDATION_FAILED(400),
    CURSOR_MISMATCH(400),
    EMAIL_LINK_INVALID(400),
    CONSENT_REQUIRED(400),
    CURRENT_PASSWORD_INVALID(400),
    MODEL_PRICE_NOT_FOUND(400),

    TOKEN_EXPIRED(401),
    TOTP_REQUIRED(401),
    INVALID_CREDENTIALS(401),

    CREDIT_INSUFFICIENT(402),

    SOURCE_RESTRICTED(403),
    ACCOUNT_BLOCKED(403),
    OPERATOR_REQUIRED(403),

    NOT_FOUND(404),

    METHOD_NOT_ALLOWED(405),

    IDEMPOTENCY_CONFLICT(409),
    EMAIL_ALREADY_EXISTS(409),
    PASSWORD_NOT_SET(409),
    ORDER_NOT_APPROVABLE(409),
    BILLING_IN_PROGRESS(409),
    WATCHLIST_LIMIT(409),
    GENERATION_IN_PROGRESS(409),
    REFUND_NOT_AVAILABLE(409),

    SNAPSHOT_EXPIRED(410),
    TOPIC_REMOVED(410),

    EDIT_CONFLICT(412),

    UNSUPPORTED_MEDIA_TYPE(415),

    RATE_LIMITED(429),

    INTERNAL_ERROR(500),

    /** reasonCode({@link UpstreamReason})로 원인을 구분한다. */
    UPSTREAM_UNAVAILABLE(503);

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }
}

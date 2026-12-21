package com.lufilt.pipeline.collection.domain.exception;

import com.lufilt.pipeline.collection.domain.ErrorClass;

/** 원인을 분류한 수집 실패. 작업이 던지면 collection_run을 FAILED와 이 error_class로 기록한다 */
public class CollectionException extends RuntimeException {

    private final ErrorClass errorClass;

    public CollectionException(ErrorClass errorClass, String message, Throwable cause) {
        super(message, cause);
        this.errorClass = errorClass;
    }

    public CollectionException(ErrorClass errorClass, String message) {
        this(errorClass, message, null);
    }

    public ErrorClass errorClass() {
        return errorClass;
    }
}

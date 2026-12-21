package com.lufilt.pipeline.collection.domain;

/** collection_run.error_class(V1 ck_run_error). 분류하지 못한 실패는 null */
public enum ErrorClass {
    AUTH, QUOTA, RATE_LIMIT, SERVER, SCHEMA
}

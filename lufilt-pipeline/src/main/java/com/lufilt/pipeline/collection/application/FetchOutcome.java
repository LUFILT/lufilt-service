package com.lufilt.pipeline.collection.application;

/**
 * 외부 API 호출 결과(플랫폼 공통). 받음(FetchResult) 또는 건너뜀(FetchSkipped).
 * 건너뜀은 정상 흐름이라 반환값으로 알리고, 작업을 멈춰야 하는 실패만 ExternalApiException으로 던짐
 */
public sealed interface FetchOutcome permits FetchResult, FetchSkipped {

    /** 쓴 쿼터. 시도마다 셈(재시도, 오류, 시간 초과 포함) */
    int quotaCost();
}

package com.lufilt.pipeline.collection.application;

import java.time.Instant;

/**
 * 외부 API 응답을 받음(플랫폼 공통). 원본 응답을 그대로 담아 원본 저장이 S3에 씀
 *
 * @param body        응답 본문 원본
 * @param collectedAt 응답을 받은 시각(회차 배정 기준, 설계 1.4)
 * @param quotaCost   쓴 쿼터. 시도마다 셈(재시도, 오류, 시간 초과 포함)
 */
public record FetchResult(byte[] body, Instant collectedAt, int quotaCost) implements FetchOutcome {
}
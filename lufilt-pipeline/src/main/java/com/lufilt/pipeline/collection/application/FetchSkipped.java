package com.lufilt.pipeline.collection.application;

import com.lufilt.pipeline.collection.domain.Platform;

/**
 * 리소스가 없거나 접근할 수 없어 건너뜀(삭제된 재생목록, 비공개 계정, 차트가 없는 카테고리 등). 실패가 아님
 *
 * @param reason 외부 API 오류 사유, 없으면 null
 */
public record FetchSkipped(Platform platform, String resource, int status, String reason, int quotaCost)
        implements FetchOutcome {
}

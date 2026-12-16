package com.lufilt.pipeline.round.application.exception;

import com.lufilt.pipeline.round.domain.Platform;
import lombok.Getter;


/**
 * 리소스가 없거나 접근할 수 없음(삭제된 재생목록, 비공개 계정, 차트가 없는 카테고리 등).
 * 실패가 아니라 건너뜀
 */
@Getter
public class ResourceUnavailableException extends RuntimeException {

    private final Platform platform;
    private final String resource;
    private final int status;
    private final String reason;
    private final int quotaCost;

    public ResourceUnavailableException(Platform platform, String resource, int status, String reason, int quotaCost) {
        super(platform + " " + resource + " 건너뜀 status=" + status + " reason=" + reason);
        this.platform = platform;
        this.resource = resource;
        this.status = status;
        this.reason = reason;
        this.quotaCost = quotaCost;
    }

    /** 재시도까지 추가해 쿼터를 넣은 메서드 */
    public ResourceUnavailableException withQuotaCost(int quotaCost) {
        return new ResourceUnavailableException(platform, resource, status, reason, quotaCost);
    }
}

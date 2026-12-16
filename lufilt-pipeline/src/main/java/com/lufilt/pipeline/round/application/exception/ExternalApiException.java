package com.lufilt.pipeline.round.application.exception;

import com.lufilt.pipeline.round.domain.ErrorClass;
import com.lufilt.pipeline.round.domain.Platform;
import com.lufilt.pipeline.round.domain.exception.CollectionException;
import lombok.Getter;

/**
 * 외부 API(YouTube, Instagram, NAVER) 호출이 실패로 끝남. AUTH, QUOTA면 작업을 멈추고 나머지는 그 호출만 실패.
 * 작업 밖으로 나가면 collection_run이 FAILED와 이 error_class로 기록됨. 메시지에 응답 본문
 */
@Getter
public class ExternalApiException extends CollectionException {

    private final Platform platform;
    private final String resource;
    /** 응답을 받지 못하면 0 */
    private final int status;
    /** 외부 API 오류, 없으면 null */
    private final String reason;
    /** 재시도까지 포함한 쓴 쿼터수  */
    private final int quotaCost;

    public ExternalApiException(ErrorClass errorClass, Platform platform, String resource, int status, String reason,
                                int quotaCost) {
        super(errorClass, platform + " " + resource + " 실패 status=" + status + " reason=" + reason);
        this.platform = platform;
        this.resource = resource;
        this.status = status;
        this.reason = reason;
        this.quotaCost = quotaCost;
    }

    /** 재시도까지 추가해 쿼터를 넣은 메서드 */
    public ExternalApiException withQuotaCost(int quotaCost) {
        return new ExternalApiException(errorClass(), platform, resource, status, reason, quotaCost);
    }
}

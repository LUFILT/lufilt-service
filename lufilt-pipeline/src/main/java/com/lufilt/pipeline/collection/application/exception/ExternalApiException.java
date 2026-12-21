package com.lufilt.pipeline.collection.application.exception;

import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import com.lufilt.pipeline.collection.domain.exception.CollectionException;
import lombok.Getter;

/**
 * 외부 API(YouTube, Instagram, NAVER) 호출이 실패로 끝남. AUTH, QUOTA면 작업을 멈추고 나머지는 그 호출만 실패.
 * 작업 밖으로 나가면 collection_run이 FAILED와 이 error_class로 기록됨. 메시지에 응답 본문
 */
@Getter
public class ExternalApiException extends CollectionException {

    private final Platform platform;
    private final String resource;
    /**
     * 응답을 받지 못하면 0
     */
    private final int status;
    /**
     * 외부 API 오류, 없으면 null
     */
    private final String reason;
    /**
     * 재시도까지 포함한 쓴 쿼터수
     */
    private final int quotaCost;

    public ExternalApiException(ErrorClass errorClass, Platform platform, String resource, int status, String reason, int quotaCost) {
        this(errorClass, platform, resource, status, reason, quotaCost, null);
    }
    /** 200이지만 형식이 예상과 다를떄 */
    public static ExternalApiException schema(Platform platform, String resource, String reason, int quotaCost, Throwable cause) {
        return new ExternalApiException(ErrorClass.SCHEMA, platform, resource, 200, reason, quotaCost, cause);
    }

    public boolean stopsJob() {
        return errorClass() == ErrorClass.AUTH || errorClass() == ErrorClass.QUOTA;
    }

    public ExternalApiException(ErrorClass errorClass, Platform platform, String resource, int status, String reason, int quotaCost, Throwable cause) {
        super(errorClass, platform + " " + resource + " 실패 status=" + status + " reason=" + reason, cause);
        this.platform = platform;
        this.resource = resource;
        this.status = status;
        this.reason = reason;
        this.quotaCost = quotaCost;
    }

}
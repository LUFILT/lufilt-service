package com.lufilt.pipeline.messaging.application;

import com.lufilt.pipeline.collection.domain.Platform;

/** 수집 이벤트 data. 메시지 키는 platform:externalId(설계 1.5 토픽 표) */
public interface CollectedEvent {

    Platform platform();

    String externalId();

    default String messageKey() {
        return platform() + ":" + externalId();
    }
}

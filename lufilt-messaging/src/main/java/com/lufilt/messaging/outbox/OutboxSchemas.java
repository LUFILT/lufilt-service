package com.lufilt.messaging.outbox;

import java.util.Set;

/** outbox_event가 있는 서비스 스키마와 알림 채널 이름 */
public final class OutboxSchemas {

    /** V1이 outbox_event를 만든 스키마 */
    public static final Set<String> SCHEMAS = Set.of("collection", "analysis", "account");

    private OutboxSchemas() {
    }

    public static String requireValid(String schema) {
        if (!SCHEMAS.contains(schema)) {
            throw new IllegalArgumentException("outbox 스키마가 아님: " + schema);
        }
        return schema;
    }

    public static String channel(String schema) {
        return "outbox_" + schema;
    }
}

package com.lufilt.messaging.event;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class EventEnvelopeTest {

    final UUID id = UUID.randomUUID();
    final Instant now = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void 필수_값이_없으면_거부() {
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(null, "t", now, "d"));
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(id, null, now, "d"));
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(id, "t", null, "d"));
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(id, "t", now, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new EventEnvelope<>(id, " ", now, "d"));
    }
}

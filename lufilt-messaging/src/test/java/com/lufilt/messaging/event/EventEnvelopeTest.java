package com.lufilt.messaging.event;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class EventEnvelopeTest {

    final UUID id = UUID.randomUUID();
    final Instant now = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void 값을_담는다() {
        var e = new EventEnvelope<>(id, "analysis.round-analyzed.v1", now, Map.of("roundAt", "2026-12-01T09:00:00+09:00"));

        assertThat(e.eventId()).isEqualTo(id);
        assertThat(e.type()).isEqualTo("analysis.round-analyzed.v1");
        assertThat(e.occurredAt()).isEqualTo(now);
        assertThat(e.data()).containsEntry("roundAt", "2026-12-01T09:00:00+09:00");
    }

    @Test
    void 필수_값이_없으면_거부() {
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(null, "t", now, "d"));
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(id, null, now, "d"));
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(id, "t", null, "d"));
        assertThatNullPointerException().isThrownBy(() -> new EventEnvelope<>(id, "t", now, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new EventEnvelope<>(id, " ", now, "d"));
    }
}

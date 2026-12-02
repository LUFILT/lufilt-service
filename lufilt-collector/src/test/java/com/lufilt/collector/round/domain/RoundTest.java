package com.lufilt.collector.round.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RoundTest {

    @ParameterizedTest
    @CsvSource({
            "2026-12-02T14:59:59+09:00, 2026-12-02T14:45:00+09:00",
            "2026-12-02T15:00:00+09:00, 2026-12-02T15:00:00+09:00",
            "2026-12-02T15:04:59.999+09:00, 2026-12-02T15:00:00+09:00",
            "2026-12-02T15:14:59+09:00, 2026-12-02T15:00:00+09:00",
            "2026-12-03T00:07:00+09:00, 2026-12-03T00:00:00+09:00",
    })
    void 시각이_속한_회차(OffsetDateTime at, OffsetDateTime expectedRound) {
        var round = Round.containing(at.toInstant());

        assertThat(round.roundAt()).isEqualTo(expectedRound.toInstant());
        assertThat(round.cutoffAt()).isEqualTo(expectedRound.plusMinutes(5).toInstant());
    }

    @Test
    void 정각이_아니거나_마감이_5분_뒤가_아니면_만들지_않는다() {
        var at = OffsetDateTime.parse("2026-12-02T15:00:00+09:00").toInstant();

        assertThatIllegalArgumentException().isThrownBy(() -> new Round(at.plusSeconds(60), at.plusSeconds(360)));
        assertThatIllegalArgumentException().isThrownBy(() -> new Round(at, at.plusSeconds(60)));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-02T15:00:00+09:00, PT15M, true",
            "2026-12-02T15:15:00+09:00, PT15M, true",
            "2026-12-02T15:00:00+09:00, PT30M, true",
            "2026-12-02T15:30:00+09:00, PT30M, true",
            "2026-12-02T15:15:00+09:00, PT30M, false",
            "2026-12-02T15:45:00+09:00, PT30M, false",
    })
    void 주기_작업은_정각_기준으로_돈다(OffsetDateTime roundAt, Duration period, boolean due) {
        assertThat(Round.containing(roundAt.toInstant()).isDue(period)).isEqualTo(due);
    }

    @Test
    void 주기는_15분의_배수만() {
        var round = Round.containing(OffsetDateTime.parse("2026-12-02T15:00:00+09:00").toInstant());

        assertThatIllegalArgumentException().isThrownBy(() -> round.isDue(Duration.ofMinutes(20)));
        assertThatIllegalArgumentException().isThrownBy(() -> round.isDue(Duration.ZERO));
    }
}

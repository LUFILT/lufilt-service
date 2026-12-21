package com.lufilt.pipeline.round.application;

import com.lufilt.pipeline.collection.domain.CollectionJob;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** 설정 바인딩 자체는 앱 컨텍스트 테스트(LufiltPipelineApplicationTests)가 application.yml로 확인 */
class RoundJobPropertiesTest {

    static Map<CollectionJob, Duration> valid() {
        var fifteen = Duration.ofMinutes(15);
        var thirty = Duration.ofMinutes(30);
        return new HashMap<>(Map.of(
                CollectionJob.CHART, fifteen, CollectionJob.WEBSUB_DETAIL, fifteen,
                CollectionJob.VIDEO_STATS, thirty, CollectionJob.IG_RECENT, thirty));
    }

    @Test
    void 회차_작업_4개의_주기를_돌려준다() {
        var properties = new RoundJobProperties(valid());

        assertThat(properties.periodOf(CollectionJob.VIDEO_STATS)).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void 회차_작업_주기가_하나라도_없으면_뜨지_않는다() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RoundJobProperties(Map.of(CollectionJob.CHART, Duration.ofMinutes(15))))
                .withMessageContaining("VIDEO_STATS");
        assertThatIllegalArgumentException().isThrownBy(() -> new RoundJobProperties(null));
    }

    @Test
    void 회차_작업이_아닌_키나_15분_배수가_아닌_주기는_뜨지_않는다() {
        var notRoundJob = valid();
        notRoundJob.put(CollectionJob.CHANNEL, Duration.ofDays(1));
        var badPeriod = valid();
        badPeriod.put(CollectionJob.CHART, Duration.ofMinutes(20));

        assertThatIllegalArgumentException().isThrownBy(() -> new RoundJobProperties(notRoundJob))
                .withMessageContaining("CHANNEL");
        assertThatIllegalArgumentException().isThrownBy(() -> new RoundJobProperties(badPeriod))
                .withMessageContaining("15분의 배수");
    }

    @Test
    void 회차_작업이_아닌_작업의_주기는_없다() {
        var properties = new RoundJobProperties(valid());

        assertThatIllegalArgumentException().isThrownBy(() -> properties.periodOf(CollectionJob.CHANNEL));
    }
}

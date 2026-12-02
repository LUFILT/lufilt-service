package com.lufilt.collector.round.infra;

import com.lufilt.collector.round.domain.CollectionJob;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

/** 설정 바인딩 자체는 앱 컨텍스트 테스트(LufiltCollectorApplicationTests)가 application.yml로 확인 */
class RoundJobPropertiesTest {

    @Test
    void 회차_작업_주기가_하나라도_없으면_뜨지_않는다() {
        var fifteen = Duration.ofMinutes(15);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RoundConfig.RoundJobProperties(Map.of(CollectionJob.CHART, fifteen)))
                .withMessageContaining("VIDEO_STATS");
        assertThatIllegalArgumentException().isThrownBy(() -> new RoundConfig.RoundJobProperties(null));
        assertThatNoException().isThrownBy(() -> new RoundConfig.RoundJobProperties(Map.of(
                CollectionJob.CHART, fifteen, CollectionJob.WEBSUB_DETAIL, fifteen,
                CollectionJob.VIDEO_STATS, Duration.ofMinutes(30), CollectionJob.IG_RECENT, Duration.ofMinutes(30))));
    }
}

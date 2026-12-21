package com.lufilt.pipeline.youtube.application;

import com.lufilt.pipeline.messaging.application.CollectedEventPublisher;
import com.lufilt.pipeline.raw.application.RawPayloadService;
import com.lufilt.pipeline.collection.application.FetchResult;
import com.lufilt.pipeline.collection.application.FetchSkipped;
import com.lufilt.pipeline.round.application.JobContext;
import com.lufilt.pipeline.round.application.RoundCollectionJob;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.catchThrowable;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class YouTubeChartJobTest {

    private static final LocalDate QUOTA_DAY = LocalDate.of(2026, 12, 21);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID PAYLOAD_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static ExternalApiException failure(ErrorClass errorClass) {
        return new ExternalApiException(errorClass, Platform.YOUTUBE, "videos", 0, null, 1);
    }
    @Mock
    private YouTubeClient youTube;
    @Mock
    private YouTubePageParser parser;
    @Mock
    private RawPayloadService rawPayloads;
    @Mock
    private CollectedEventPublisher publisher;
    @Mock
    private YouTubeChartCategoryService chartCategories;
    @Mock
    private JobContext context;

    @InjectMocks
    private YouTubeChartJob job;

    @BeforeEach
    void setUp() {
        lenient().when(context.quotaDay()).thenReturn(QUOTA_DAY);
        lenient().when(context.runId()).thenReturn(RUN_ID);
    }

    /** 해석, 저장, 발행이 모두 성공하게 둠 */
    private void saveSucceeds() {
        given(parser.parse(any(), any(), any())).willReturn(new YouTubePage(List.of(), List.of(), null));
        given(rawPayloads.store(any(), anyInt(), any(), any(), anyInt())).willReturn(PAYLOAD_ID);
        given(publisher.publish(any(), any())).willReturn(CompletableFuture.completedFuture(null));
    }

    private static FetchResult fetched() {
        return new FetchResult(new byte[0], Instant.parse("2026-12-21T00:00:00Z"), 1);
    }

    private static FetchSkipped skipped() {
        return new FetchSkipped(Platform.YOUTUBE, "videos", 400, "videoChartNotFound", 1);
    }

    @Test
    void 모든_카테고리를_받으면_SUCCEEDED이고_카테고리마다_저장과_발행() {
        given(chartCategories.forDay("KR", QUOTA_DAY)).willReturn(List.of("10", "20"));
        given(youTube.chartVideos(any(), any(), any())).willReturn(fetched());
        saveSucceeds();

        RoundCollectionJob.Result result = job.collect(context);

        assertThat(result).isEqualTo(RoundCollectionJob.Result.SUCCEEDED);
        then(rawPayloads).should().store(eq(RUN_ID), eq(1), eq(Platform.YOUTUBE), any(), eq(0));
        then(rawPayloads).should().store(eq(RUN_ID), eq(2), eq(Platform.YOUTUBE), any(), eq(0));
        then(rawPayloads).should(times(2)).markPublished(PAYLOAD_ID);
    }
    @Test
    void 쿼터_소진이면_남은_카테고리를_부르지_않고_멈춤() {
        given(chartCategories.forDay("KR", QUOTA_DAY)).willReturn(List.of("10", "20"));
        ExternalApiException quota = failure(ErrorClass.QUOTA);
        given(youTube.chartVideos(any(), any(), any())).willThrow(quota);

        Throwable thrown = catchThrowable(() -> job.collect(context));

        assertThat(thrown).isSameAs(quota);
        then(youTube).should(times(1)).chartVideos(any(), any(), any());
    }

    @Test
    void 서버_오류는_그_카테고리만_버리고_다음_카테고리를_계속_수집() {
        given(chartCategories.forDay("KR", QUOTA_DAY)).willReturn(List.of("10", "20"));
        given(youTube.chartVideos(any(), any(), any()))
                .willThrow(failure(ErrorClass.SERVER))
                .willReturn(fetched());
        saveSucceeds();

        RoundCollectionJob.Result result = job.collect(context);

        assertThat(result).isEqualTo(RoundCollectionJob.Result.PARTIAL);
        then(youTube).should(times(2)).chartVideos(any(), any(), any());
        then(rawPayloads).should().store(eq(RUN_ID), eq(2), eq(Platform.YOUTUBE), any(), eq(0));
    }

    @Test
    void 모든_카테고리가_실패하면_마지막_실패를_던짐() {
        given(chartCategories.forDay("KR", QUOTA_DAY)).willReturn(List.of("10", "20"));
        ExternalApiException first = failure(ErrorClass.SERVER);
        ExternalApiException last = failure(ErrorClass.SERVER);
        given(youTube.chartVideos(any(), any(), any())).willThrow(first,  last);

        Throwable thrown = catchThrowable(() -> job.collect(context));

        assertThat(thrown).isSameAs(last);
        then(youTube).should(times(2)).chartVideos(any(), any(), any());
        then(rawPayloads).should(never()).store(any(), anyInt(), any(), any(), anyInt());
    }

}

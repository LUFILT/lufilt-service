package com.lufilt.pipeline.youtube.infra;


import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.lufilt.pipeline.quota.application.QuotaBudgetRepository;
import com.lufilt.pipeline.quota.application.QuotaProperties;
import com.lufilt.pipeline.quota.application.QuotaService;
import com.lufilt.pipeline.quota.domain.QuotaType;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import com.lufilt.pipeline.collection.domain.Platform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

public class HttpYouTubeClientTest {

    private static final Instant NOW = Instant.parse("2026-12-17T00:00:00Z");

    @RegisterExtension
    static final WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort()).build();
    private HttpYouTubeClient client;
    private QuotaBudgetRepository quotaBudgetRepository;

    @BeforeEach
    void setUp() {
        YouTubeProperties properties = new YouTubeProperties("test-key", 5,
                new YouTubeProperties.Request("snippet", "contentDetails", 50),
                new YouTubeProperties.Retry(3, Duration.ofMillis(10), 1.0),
                new YouTubeProperties.Errors(
                        Map.of(ErrorClass.QUOTA, Set.of("quotaExceeded")),
                        Set.of("playlistNotFound")));

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(200));
        factory.setReadTimeout(Duration.ofMillis(200));
        RestClient restClient = RestClient.builder()
                .baseUrl(wireMock.baseUrl())
                .requestFactory(factory)
                .build();
        YouTubeApi api = HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(YouTubeApi.class);

        quotaBudgetRepository = mock(QuotaBudgetRepository.class);
        given(quotaBudgetRepository.reserve(any(), any(), any(), anyInt(), anyInt())).willReturn(true);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        QuotaService quota = new QuotaService(quotaBudgetRepository, new QuotaProperties(
                Map.of(Platform.YOUTUBE, Map.of(QuotaType.GENERAL, 10000, QuotaType.SEARCH, 100))), clock);

        client = new HttpYouTubeClient(api, properties,
                new YouTubeConfig().youTubeRetryTemplate(properties),
                new YouTubeErrorClassifier(JsonMapper.builder().build(), properties),
                quota,
                clock);
    }

    @Test
    void 응답이_늦으면_재시도를_다_쓰고_SERVER로_실패() {
        wireMock.stubFor(get(urlPathEqualTo("/videos")).willReturn(ok().withFixedDelay(500)));

        ExternalApiException e = catchThrowableOfType(ExternalApiException.class,
                () -> client.chartVideos("KR", "10", null));

        assertThat(e).isNotNull();
        assertThat(e.errorClass()).isEqualTo(ErrorClass.SERVER);
        assertThat(e.getStatus()).isZero();
        assertThat(e.getQuotaCost()).isEqualTo(4);
        wireMock.verify(4, getRequestedFor(urlPathEqualTo("/videos")));
    }

    @Test
    void 쿼터_소진은_재시도하지_않고_QUOTA로_실패() {
        wireMock.stubFor(get(urlPathEqualTo("/videos")).willReturn(status(403).withBody("""
                {"error": {"errors": [{"reason": "quotaExceeded"}]}}""")));

        ExternalApiException e = catchThrowableOfType(ExternalApiException.class,
                () -> client.chartVideos("KR", "10", null));

        assertThat(e).isNotNull();
        assertThat(e.errorClass()).isEqualTo(ErrorClass.QUOTA);
        assertThat(e.getQuotaCost()).isEqualTo(1);
        wireMock.verify(1, getRequestedFor(urlPathEqualTo("/videos")));
        verify(quotaBudgetRepository).exhaust(Platform.YOUTUBE, QuotaType.GENERAL, Platform.YOUTUBE.quotaWindowStart(NOW));
    }
}

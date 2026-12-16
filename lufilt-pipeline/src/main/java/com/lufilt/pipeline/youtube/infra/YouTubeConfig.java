package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.round.infra.ExternalApiLogInterceptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

/** YouTube HTTP Service Client 그룹. 주소, 타임아웃은 yml(spring.http.serviceclient.youtube) */
@Configuration
@EnableConfigurationProperties(YouTubeProperties.class)
@ImportHttpServices(group = YouTubeConfig.GROUP, types = YouTubeApi.class)
public class YouTubeConfig {

    /** 그룹 이름. yml 키 spring.http.serviceclient.youtube와 같아야 함 */
    static final String GROUP = "youtube";

    /** 키는 URL이 아니라 헤더로 보냄(URL은 로그에 남음). 4xx, 5xx는 YouTubeErrorHandler가 예외로 바꿈 */
    @Bean
    RestClientHttpServiceGroupConfigurer youTubeGroupConfigurer(YouTubeProperties properties,
                                                                YouTubeErrorHandler errorHandler,
                                                                ExternalApiLogInterceptor logInterceptor) {
        return groups -> groups.filterByName(GROUP).forEachClient((group, builder) -> builder
                .defaultHeader("X-Goog-Api-Key", properties.apiKey())
                .requestInterceptor(logInterceptor)
                .defaultStatusHandler(HttpStatusCode::isError, errorHandler));
    }

    /** 재시도 대상은 5xx와 연결 실패, 시간 초과. 4xx는 오류 처리기가 바로 실패나 건너뜀으로 바꿈 */
    @Bean
    RetryTemplate youTubeRetryTemplate(YouTubeProperties properties) {
        YouTubeProperties.Retry retry = properties.retry();
        RetryPolicy policy = RetryPolicy.builder()
                .includes(HttpServerErrorException.class, ResourceAccessException.class)
                .maxRetries(retry.maxRetries())
                .delay(retry.delay())
                .multiplier(retry.multiplier())
                .build();
        return new RetryTemplate(policy);
    }
}

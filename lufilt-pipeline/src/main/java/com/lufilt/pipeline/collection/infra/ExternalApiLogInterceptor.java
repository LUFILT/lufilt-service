package com.lufilt.pipeline.collection.infra;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * 외부 API(YouTube, Instagram, NAVER) 호출 로그: 메서드, URL, 상태 코드, 소요 시간.
 * 헤더(키, Authorization)는 남기지 않고, URL의 key= 값은 ****로 가림
 */
@Slf4j
@Component
public class ExternalApiLogInterceptor implements ClientHttpRequestInterceptor {

    private static final Pattern KEY_PARAM = Pattern.compile("([?&]key=)[^&]*", Pattern.CASE_INSENSITIVE);

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        long start = System.nanoTime();
        String url = KEY_PARAM.matcher(request.getURI().toString()).replaceAll("$1****");
        try {
            ClientHttpResponse response = execution.execute(request, body);
            log.info("외부 API 호출 method={} url={} status={} elapsedMs={}",
                    request.getMethod(), url, response.getStatusCode().value(), elapsedMs(start));
            return response;
        } catch (IOException e) {
            log.warn("외부 API 호출 실패 method={} url={} elapsedMs={} error={}",
                    request.getMethod(), url, elapsedMs(start), e.toString());
            throw e;
        }
    }

    private static long elapsedMs(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}

package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.round.application.exception.ExternalApiException;
import com.lufilt.pipeline.round.application.exception.ResourceUnavailableException;
import com.lufilt.pipeline.round.domain.ErrorClass;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.HttpServerErrorException;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class YouTubeErrorHandlerTest {

    /** 오류 처리기는 errors만 씀. 요청, 재시도 설정은 쓰지 않아 null */
    private final YouTubeProperties properties = new YouTubeProperties("test-key", 5, null, null, new YouTubeProperties.Errors(
            Map.of(ErrorClass.AUTH, Set.of("API_KEY_INVALID"), ErrorClass.QUOTA, Set.of("quotaExceeded")),
            Set.of("videoChartNotFound")));
    private final YouTubeErrorHandler handler = new YouTubeErrorHandler(JsonMapper.builder().build(), properties);

    @Test
    void 키_오류는_400이어도_ErrorInfo를_보고_AUTH() {
        Throwable e = handle(400, """
                {"error": {"errors": [{"reason": "badRequest"}],
                  "details": [{"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "API_KEY_INVALID"}]}}""");

        assertThat(e).isExactlyInstanceOf(ExternalApiException.class);
        assertThat(((ExternalApiException) e).errorClass()).isEqualTo(ErrorClass.AUTH);
        assertThat(((ExternalApiException) e).getReason()).isEqualTo("API_KEY_INVALID");
    }

    @Test
    void 쿼터_소진은_QUOTA() {
        Throwable e = handle(403, """
                {"error": {"errors": [{"reason": "quotaExceeded"}]}}""");

        assertThat(((ExternalApiException) e).errorClass()).isEqualTo(ErrorClass.QUOTA);
    }

    @Test
    void 차트_없음은_400이어도_건너뜀() {
        Throwable e = handle(400, """
                {"error": {"errors": [{"reason": "videoChartNotFound"}]}}""");

        assertThat(e).isInstanceOf(ResourceUnavailableException.class);
    }

    @Test
    void 표에_없는_사유의_403은_건너뜀() {
        Throwable e = handle(403, """
                {"error": {"errors": [{"reason": "somethingNew"}]}}""");

        assertThat(e).isInstanceOf(ResourceUnavailableException.class);
        assertThat(((ResourceUnavailableException) e).getReason()).isEqualTo("somethingNew");
    }

    @Test
    void 범용_사유는_상태_코드로() {
        String required = """
                {"error": {"errors": [{"reason": "required"}]}}""";

        assertThat(((ExternalApiException) handle(400, required)).errorClass()).isEqualTo(ErrorClass.SCHEMA);
        assertThat(((ExternalApiException) handle(401, required)).errorClass()).isEqualTo(ErrorClass.AUTH);
    }

    @Test
    void 리소스는_요청_경로의_마지막_부분() {
        Throwable e = handle(404, "{}");

        assertThat(((ResourceUnavailableException) e).getResource()).isEqualTo("videos");
    }

    @ParameterizedTest
    @CsvSource({
            "400, SCHEMA",
            "401, AUTH",
            "429, RATE_LIMIT",
            "409, "
    })
    void 사유가_없으면_상태_코드로_실패(int status, ErrorClass errorClass) {
        Throwable e = handle(status, "");

        assertThat(e).isExactlyInstanceOf(ExternalApiException.class);
        assertThat(((ExternalApiException) e).errorClass()).isEqualTo(errorClass);
    }

    @ParameterizedTest
    @CsvSource({"500", "503"})
    void 본문을_읽지_못한_5xx는_재시도_대상(int status) {
        Throwable e = handle(status, "<html>Service Unavailable</html>");

        assertThat(e).isInstanceOf(HttpServerErrorException.class);
        assertThat(((HttpServerErrorException) e).getStatusCode().value()).isEqualTo(status);
    }

    private Throwable handle(int status, String body) {
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET,
                URI.create("https://www.googleapis.com/youtube/v3/videos?part=snippet"));
        MockClientHttpResponse response = new MockClientHttpResponse(body.getBytes(StandardCharsets.UTF_8),
                HttpStatusCode.valueOf(status));
        return catchThrowable(() -> handler.handle(request, response));
    }
}

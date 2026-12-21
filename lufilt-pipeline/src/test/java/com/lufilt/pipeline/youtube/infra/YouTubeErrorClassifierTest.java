package com.lufilt.pipeline.youtube.infra;

import com.lufilt.pipeline.collection.application.FetchSkipped;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.ErrorClass;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class YouTubeErrorClassifierTest {

    /** 분류기는 errors만 씀. 요청, 재시도 설정은 쓰지 않아 null */
    private final YouTubeProperties properties = new YouTubeProperties("test-key", 5, null, null, new YouTubeProperties.Errors(
            Map.of(ErrorClass.AUTH, Set.of("API_KEY_INVALID"), ErrorClass.QUOTA, Set.of("quotaExceeded")),
            Set.of("videoChartNotFound")));
    private final YouTubeErrorClassifier classifier = new YouTubeErrorClassifier(JsonMapper.builder().build(), properties);

    @Test
    void 키_오류는_400이어도_ErrorInfo를_보고_AUTH() {
        ExternalApiException e = failure(400, """
                {"error": {"errors": [{"reason": "badRequest"}],
                  "details": [{"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "API_KEY_INVALID"}]}}""");

        assertThat(e.errorClass()).isEqualTo(ErrorClass.AUTH);
        assertThat(e.getReason()).isEqualTo("API_KEY_INVALID");
    }

    @Test
    void 쿼터_소진은_QUOTA이고_쿼터는_받은_값() {
        ExternalApiException e = failure(403, """
                {"error": {"errors": [{"reason": "quotaExceeded"}]}}""");

        assertThat(e.errorClass()).isEqualTo(ErrorClass.QUOTA);
        assertThat(e.getQuotaCost()).isEqualTo(3);
    }

    @Test
    void 차트_없음은_400이어도_건너뜀() {
        FetchSkipped skipped = skipped(400, """
                {"error": {"errors": [{"reason": "videoChartNotFound"}]}}""");

        assertThat(skipped.reason()).isEqualTo("videoChartNotFound");
        assertThat(skipped.quotaCost()).isEqualTo(3);
    }

    @Test
    void 표에_없는_사유의_403은_건너뜀() {
        FetchSkipped skipped = skipped(403, """
                {"error": {"errors": [{"reason": "somethingNew"}]}}""");

        assertThat(skipped.status()).isEqualTo(403);
        assertThat(skipped.reason()).isEqualTo("somethingNew");
    }

    @Test
    void 범용_사유는_상태_코드로() {
        String required = """
                {"error": {"errors": [{"reason": "required"}]}}""";

        assertThat(failure(400, required).errorClass()).isEqualTo(ErrorClass.SCHEMA);
        assertThat(failure(401, required).errorClass()).isEqualTo(ErrorClass.AUTH);
    }

    @ParameterizedTest
    @CsvSource({
            "400, SCHEMA",
            "401, AUTH",
            "429, RATE_LIMIT",
            "500, SERVER",
            "503, SERVER",
            "409, "
    })
    void 사유가_없으면_상태_코드로_실패(int status, ErrorClass errorClass) {
        assertThat(failure(status, "<html>error</html>").errorClass()).isEqualTo(errorClass);
    }

    private FetchSkipped skipped(int status, String body) {
        return classifier.skippedOrThrow("videos", status, body.getBytes(StandardCharsets.UTF_8), 3);
    }

    private ExternalApiException failure(int status, String body) {
        return catchThrowableOfType(ExternalApiException.class,
                () -> classifier.skippedOrThrow("videos", status, body.getBytes(StandardCharsets.UTF_8), 3));
    }
}

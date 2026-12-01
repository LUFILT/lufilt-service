package com.lufilt.api.common.web;

import com.lufilt.common.error.ErrorCode;
import com.lufilt.common.error.LufiltException;
import com.lufilt.common.error.UpstreamReason;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

@WebMvcTest(controllers = ProblemDetailsAdviceTest.TestController.class)
@Import({ProblemDetailsAdvice.class, ProblemDetailsAdviceTest.TestController.class})
class ProblemDetailsAdviceTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void LufiltException은_상태와_code로_응답() {
        var result = mvc.get().uri("/test/edit-conflict").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.PRECONDITION_FAILED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        var json = assertThat(result).bodyJson();
        json.extractingPath("$.status").isEqualTo(412);
        json.extractingPath("$.code").isEqualTo("EDIT_CONFLICT");
        json.extractingPath("$.detail").isEqualTo("다른 기기에서 먼저 바뀜");
        json.doesNotHavePath("$.reasonCode");
    }

    @Test
    void UPSTREAM_UNAVAILABLE은_reasonCode를_넣는다() {
        var result = mvc.get().uri("/test/upstream").exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        var json = assertThat(result).bodyJson();
        json.extractingPath("$.code").isEqualTo("UPSTREAM_UNAVAILABLE");
        json.extractingPath("$.reasonCode").isEqualTo("DB_UNAVAILABLE");
    }

    @Test
    void 요청_값_오류는_VALIDATION_FAILED() {
        assertThat(mvc.get().uri("/test/param"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void 없는_경로는_NOT_FOUND() {
        assertThat(mvc.get().uri("/test/none"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }

    @Test
    void 지원하지_않는_메서드는_METHOD_NOT_ALLOWED() {
        assertThat(mvc.delete().uri("/test/edit-conflict"))
                .hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                .bodyJson().extractingPath("$.code").isEqualTo("METHOD_NOT_ALLOWED");
    }

    @Test
    void 지원하지_않는_Content_Type은_UNSUPPORTED_MEDIA_TYPE() {
        assertThat(mvc.post().uri("/test/json").contentType(MediaType.TEXT_PLAIN).content("x"))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .bodyJson().extractingPath("$.code").isEqualTo("UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void 처리하지_못한_예외는_INTERNAL_ERROR이고_메시지를_숨긴다() {
        var result = mvc.get().uri("/test/boom").exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
        assertThat(result).bodyText().doesNotContain("내부 비밀");
    }

    @Test
    void 표준_예외의_503에는_INTERNAL_ERROR를_붙이지_않는다() {
        assertThat(mvc.get().uri("/test/async-timeout"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .bodyJson().doesNotHavePath("$.code");
    }

    @Test
    void 표준_예외의_503에는_INTERNAL_ERROR를_붙이지_않는다() throws Exception {
        mvc.perform(get("/test/async-timeout"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @RestController
    static class TestController {

        @GetMapping("/test/async-timeout")
        void asyncTimeout() throws AsyncRequestTimeoutException {
            throw new AsyncRequestTimeoutException();
        }

        @GetMapping("/test/edit-conflict")
        void editConflict() {
            throw new LufiltException(ErrorCode.EDIT_CONFLICT, "다른 기기에서 먼저 바뀜");
        }

        @GetMapping("/test/upstream")
        void upstream() {
            throw LufiltException.upstreamUnavailable(UpstreamReason.DB_UNAVAILABLE, "DB 장애", null);
        }

        @GetMapping("/test/param")
        String param(@RequestParam int limit) {
            return String.valueOf(limit);
        }

        @PostMapping(path = "/test/json", consumes = MediaType.APPLICATION_JSON_VALUE)
        String json(@RequestBody String body) {
            return body;
        }

        @GetMapping("/test/async-timeout")
        void asyncTimeout() {
            throw new AsyncRequestTimeoutException();
        }

        @GetMapping("/test/boom")
        void boom() {
            throw new IllegalStateException("내부 비밀");
        }
    }
}

package com.lufilt.api.common.web;

import com.lufilt.common.error.ErrorCode;
import com.lufilt.common.error.LufiltException;
import com.lufilt.common.error.UpstreamReason;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProblemDetailsAdviceTest.TestController.class)
@Import({ProblemDetailsAdvice.class, ProblemDetailsAdviceTest.TestController.class})
class ProblemDetailsAdviceTest {

    @Autowired
    MockMvc mvc;

    @Test
    void LufiltException은_상태와_code로_응답() throws Exception {
        mvc.perform(get("/test/edit-conflict"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(412))
                .andExpect(jsonPath("$.code").value("EDIT_CONFLICT"))
                .andExpect(jsonPath("$.detail").value("다른 기기에서 먼저 바뀜"))
                .andExpect(jsonPath("$.reasonCode").doesNotExist());
    }

    @Test
    void UPSTREAM_UNAVAILABLE은_reasonCode를_넣는다() throws Exception {
        mvc.perform(get("/test/upstream"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("UPSTREAM_UNAVAILABLE"))
                .andExpect(jsonPath("$.reasonCode").value("DB_UNAVAILABLE"));
    }

    @Test
    void 요청_값_오류는_VALIDATION_FAILED() throws Exception {
        mvc.perform(get("/test/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void 없는_경로는_NOT_FOUND() throws Exception {
        mvc.perform(get("/test/none"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void 지원하지_않는_메서드는_METHOD_NOT_ALLOWED() throws Exception {
        mvc.perform(delete("/test/edit-conflict"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void 지원하지_않는_Content_Type은_UNSUPPORTED_MEDIA_TYPE() throws Exception {
        mvc.perform(post("/test/json").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void 처리하지_못한_예외는_INTERNAL_ERROR이고_메시지를_숨긴다() throws Exception {
        mvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("내부 비밀"))));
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

        @GetMapping("/test/boom")
        void boom() {
            throw new IllegalStateException("내부 비밀");
        }
    }
}

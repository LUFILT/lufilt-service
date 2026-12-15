package com.lufilt.api.common.web;

import com.lufilt.api.common.error.ErrorCode;
import com.lufilt.api.common.error.LufiltException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Optional;

/**
 * 오류 응답을 RFC 9457 Problem Details + code 필드로 통일한다.
 * 설계: docs/design/api-1-2-common-errors.md
 */
@RestControllerAdvice
public class ProblemDetailsAdvice extends ResponseEntityExceptionHandler {

    static final String CODE = "code";
    static final String REASON_CODE = "reasonCode";

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);

    @ExceptionHandler(LufiltException.class)
    ResponseEntity<ProblemDetail> handleLufilt(LufiltException e) {
        var code = e.errorCode();
        if (code.httpStatus() >= 500) {
            log.error("오류 응답 code={}", code, e);
        } else {
            log.info("오류 응답 code={} detail={}", code, e.getMessage());
        }
        var body = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(code.httpStatus()), e.getMessage());
        body.setProperty(CODE, code.name());
        e.upstreamReason().ifPresent(r -> body.setProperty(REASON_CODE, r.name()));
        return ResponseEntity.status(code.httpStatus()).body(body);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception e) {
        log.error("처리하지 못한 예외", e);
        // 내부 정보가 새지 않게 detail에 예외 메시지를 넣지 않음
        var body = ProblemDetail.forStatus(ErrorCode.INTERNAL_ERROR.httpStatus());
        body.setProperty(CODE, ErrorCode.INTERNAL_ERROR.name());
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.httpStatus()).body(body);
    }

    /** 스프링 MVC 표준 예외(검증 실패, 없는 경로 등)에도 code를 붙인다. 매핑이 없는 상태(406 등)는 code 없이 둔다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        // 표준 예외는 body가 null로 들어오고 super에서 ProblemDetail이 만들어지므로 결과에 붙인다
        var response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            codeFor(statusCode).ifPresent(code -> problem.setProperty(CODE, code.name()));
        }
        return response;
    }

    private static Optional<ErrorCode> codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> Optional.of(ErrorCode.VALIDATION_FAILED);
            case 404 -> Optional.of(ErrorCode.NOT_FOUND);
            case 405 -> Optional.of(ErrorCode.METHOD_NOT_ALLOWED);
            case 415 -> Optional.of(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
            case 500 -> Optional.of(ErrorCode.INTERNAL_ERROR);
            // 503은 원인(reasonCode)이 필요해 LufiltException.upstreamUnavailable로만 응답한다
            default -> Optional.empty();
        };
    }
}

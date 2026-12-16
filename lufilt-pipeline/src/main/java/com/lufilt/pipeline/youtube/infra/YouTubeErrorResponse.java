package com.lufilt.pipeline.youtube.infra;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** youtube data api v3 오류 응답 {"error": {...}}. 분류에 필요한 필드만 두고 나머지는 무시 */
@JsonIgnoreProperties(ignoreUnknown = true)
record YouTubeErrorResponse(Body error) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Body(List<Item> errors, List<Detail> details) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(String reason) {
    }

    /** details[]. @type이 ErrorInfo인 항목에만 reason이 있음 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Detail(@JsonProperty("@type") String type, String reason) {

        private static final String ERROR_INFO_TYPE = "type.googleapis.com/google.rpc.ErrorInfo";

        boolean isErrorInfo() {
            return ERROR_INFO_TYPE.equals(type);
        }
    }
}

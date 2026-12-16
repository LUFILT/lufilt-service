package com.lufilt.pipeline.youtube.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Objects;

/** videos.list 응답. nextPageToken은 마지막 페이지면 null */
@JsonIgnoreProperties(ignoreUnknown = true)
public record YouTubeVideoListResponse(List<YouTubeVideoResponse> items, String nextPageToken) {

    /** items가 없으면 빈 목록 */
    public YouTubeVideoListResponse {
        items = Objects.requireNonNullElse(items, List.of());
    }
}

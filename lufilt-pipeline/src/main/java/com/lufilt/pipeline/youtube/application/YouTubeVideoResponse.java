package com.lufilt.pipeline.youtube.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/** videos.list 응답의 영상 하나(items[]). 요청하지 않은 part, 숨김 값은 null */
@JsonIgnoreProperties(ignoreUnknown = true)
public record YouTubeVideoResponse(String id, Snippet snippet, Statistics statistics,
                                   PaidProductPlacementDetails paidProductPlacementDetails) {

    /** id나 snippet이 없으면 이벤트를 만들 수 없음 */
    public boolean isComplete() {
        return id != null && snippet != null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Snippet(Instant publishedAt, String channelId, String title, String description,
                          String channelTitle, String categoryId) {
    }

    /** 숫자가 문자열로 옴("123"). 숨김이면 필드가 없어 null */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Statistics(Long viewCount, Long likeCount, Long commentCount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PaidProductPlacementDetails(Boolean hasPaidProductPlacement) {
    }
}

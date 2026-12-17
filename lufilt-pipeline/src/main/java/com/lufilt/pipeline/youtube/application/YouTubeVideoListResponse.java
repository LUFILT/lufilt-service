package com.lufilt.pipeline.youtube.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** videos.list 응답. kind는 응답 종류(youtube#videoListResponse), 결과가 없으면 items가 null, nextPageToken은 마지막 페이지면 null */
@JsonIgnoreProperties(ignoreUnknown = true)
public record YouTubeVideoListResponse(String kind, List<YouTubeVideoResponse> items, String nextPageToken) {
}

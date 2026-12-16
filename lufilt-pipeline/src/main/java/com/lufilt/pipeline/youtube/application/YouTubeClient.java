package com.lufilt.pipeline.youtube.application;

import com.lufilt.pipeline.round.application.FetchResult;

import java.util.List;
import java.util.Map;

/**
 * YouTube Data API 호출 포트. 트랜잭션 밖에서 부름. 모든 메서드는 원본 응답을 돌려줌.
 * 실패: ExternalApiException(작업 실패), ResourceUnavailableException(건너뜀)
 *
 */
public interface YouTubeClient {

    /** videos.list(chart=mostPopular), pageToken은 첫 페이지면 null */
    FetchResult chartVideos(String regionCode, String categoryId, String pageToken);

    /** videos.list(id) */
    FetchResult videos(List<String> videoIds, String part);

    /** channels.list(id) */
    FetchResult channels(List<String> channelIds, String part);

    /** playlistItems.list, pageToken은 첫 페이지면 null */
    FetchResult playlistItems(String playlistId, String pageToken);

    /** search.list. 쿼터를 일반 unit과 따로 하루 호출 수로 셈 */
    FetchResult search(Map<String, String> query);
}
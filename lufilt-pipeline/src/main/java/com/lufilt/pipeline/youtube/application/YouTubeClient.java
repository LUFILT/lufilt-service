package com.lufilt.pipeline.youtube.application;

import com.lufilt.pipeline.collection.application.FetchOutcome;

import java.util.List;
import java.util.Map;

/**
 * YouTube Data API 호출 포트. 트랜잭션 밖에서 부름. 모든 메서드는 원본 응답을 돌려줌.
 * 받으면 FetchResult, 건너뛸 오류면 FetchSkipped. 작업을 멈춰야 하는 실패는 ExternalApiException
 *
 */
public interface YouTubeClient {

    /** videos.list(chart=mostPopular), pageToken은 첫 페이지면 null */
    FetchOutcome chartVideos(String regionCode, String categoryId, String pageToken);

    /** videos.list(id) */
    FetchOutcome videos(List<String> videoIds, String part);

    /** channels.list(id) */
    FetchOutcome channels(List<String> channelIds, String part);

    /** playlistItems.list, pageToken은 첫 페이지면 null */
    FetchOutcome playlistItems(String playlistId, String pageToken);

    /** search.list. 쿼터를 일반 unit과 따로 하루 호출 수로 셈 */
    FetchOutcome search(Map<String, String> query);

    /** video categories list , daily 1회 */
    FetchOutcome videoCategories(String regionCode);
}
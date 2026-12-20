package com.lufilt.pipeline.youtube.infra;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.Map;

/**
 * YouTube Data API v3 (HTTP Service Client). 원본 응답을 그대로 받음.
 * 주소, 타임아웃은 spring.http.serviceclient.youtube, 키 헤더와 오류 처리는 YouTubeConfig.
 * required = false인 값이 null이면 그 파라미터를 생략함
 */
@HttpExchange
public interface YouTubeApi {

    /** videos.list(chart=mostPopular) */
    @GetExchange("/videos")
    byte[] getChartVideos(@RequestParam("part") String part,
                          @RequestParam("chart") String chart,
                          @RequestParam("regionCode") String regionCode,
                          @RequestParam(value = "videoCategoryId", required = false) String categoryId,
                          @RequestParam("maxResults") int maxResults,
                          @RequestParam(value = "pageToken", required = false) String pageToken);

    /** videos.list(id). ids는 쉼표로 이은 최대 50개 */
    @GetExchange("/videos")
    byte[] getVideos(@RequestParam("part") String part, @RequestParam("id") String ids);

    /** channels.list(id). ids는 쉼표로 이은 최대 50개 */
    @GetExchange("/channels")
    byte[] getChannels(@RequestParam("part") String part, @RequestParam("id") String ids);

    /** playlistItems.list */
    @GetExchange("/playlistItems")
    byte[] getPlaylistItems(@RequestParam("part") String part,
                            @RequestParam("playlistId") String playlistId,
                            @RequestParam("maxResults") int maxResults,
                            @RequestParam(value = "pageToken", required = false) String pageToken);

    /** search.list. 조건 조합이 다양해서 맵으로 받음(포트도 맵) */
    @GetExchange("/search")
    byte[] search(@RequestParam Map<String, String> query);

    /** video categories list , daily 1회 */
    @GetExchange("/videoCategories")
    byte[] getVideoCategories(@RequestParam("part") String part,
                              @RequestParam("regionCode") String regionCode);
}

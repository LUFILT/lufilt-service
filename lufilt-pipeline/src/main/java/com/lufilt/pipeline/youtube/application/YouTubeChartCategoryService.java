package com.lufilt.pipeline.youtube.application;

import com.lufilt.pipeline.collection.application.FetchOutcome;
import com.lufilt.pipeline.collection.application.FetchResult;
import com.lufilt.pipeline.collection.application.exception.ExternalApiException;
import com.lufilt.pipeline.collection.domain.Platform;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class YouTubeChartCategoryService {

    private static final String RESOURCE = "videoCategories";
    private static final String CATEGORY_LIST_KIND = "youtube#videoCategoryListResponse";
    private final YouTubeClient youTubeClient;
    private final JsonMapper json;

    /** 마지막으로 받은 쿼터 날짜 */
    private String cachedRegionCode;
    private LocalDate cachedDay;
    private List<String> cachedIds = List.of();

    public synchronized List<String> forDay (String regionCode, LocalDate quotaDay) {
        if (regionCode.equals(cachedRegionCode) && quotaDay.equals(cachedDay)) {
            return cachedIds;
        }

        FetchOutcome outcome = youTubeClient.videoCategories(regionCode);
        if (!(outcome instanceof FetchResult result)) {
            throw new IllegalStateException("카테고리 못받음 regionCode = " + regionCode);
        }
        cachedIds = parse(result);
        cachedRegionCode = regionCode;
        cachedDay = quotaDay;
        log.info("차트 카테고리 갱신 quotaDay = {} count= {}", quotaDay, cachedIds.size());
        return cachedIds;
    }

    private List<String> parse(FetchResult result) {
        YouTubeCategoriesResponse response;
        try {
            response = json.readValue(result.body(), YouTubeCategoriesResponse.class);
        } catch (JacksonException e) {
            throw ExternalApiException.schema(Platform.YOUTUBE, RESOURCE, "unreadableBody", result.quotaCost(), e);
        }
        if (response == null || !CATEGORY_LIST_KIND.equals(response.kind()) || response.items() == null) {
            throw ExternalApiException.schema(Platform.YOUTUBE, RESOURCE, "unexpectedKind", result.quotaCost(), null);
        }
        return response.items().stream()
                .filter(item -> item.id() != null && item.snippet() != null && item.snippet().assignable())
                .map(YouTubeCategoriesResponse.Item::id)
                .toList();
    }
}

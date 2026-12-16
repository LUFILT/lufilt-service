package com.lufilt.pipeline.youtube.application;

import com.lufilt.messaging.event.EventEnvelope;
import com.lufilt.pipeline.messaging.application.ItemCollectedEvent;
import com.lufilt.pipeline.messaging.application.VideoStatsPolledEvent;

import java.util.List;

/** videos.list 한 페이지의 발행할 봉투. 같은 영상이 두 목록에 같은 순서로 들어 있음. nextPageToken은 마지막 페이지면 null */
public record YouTubeVideoPage(List<EventEnvelope<ItemCollectedEvent>> items,
                               List<EventEnvelope<VideoStatsPolledEvent>> stats,
                               String nextPageToken) {
}

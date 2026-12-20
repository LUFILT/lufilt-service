package com.lufilt.pipeline.youtube.application;

import java.util.List;

public record YouTubeCategoriesResponse(String kind, List<Item> items) {
    public record Item (String id, Snippet snippet) {
    }

    /** assignable이 false인 카테고리는 영상에 지정x 차트x */
    public record Snippet (String title, boolean assignable) {
    }
}

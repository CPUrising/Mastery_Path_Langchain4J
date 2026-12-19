package com.masterypath.learning.dto;

public record PathSummary(
        String id,
        String topic,
        String goal,
        String createdAt,
        int moduleCount,
        int knowledgePointCount,
        int masteredCount,
        int dueReviewCount) {
}

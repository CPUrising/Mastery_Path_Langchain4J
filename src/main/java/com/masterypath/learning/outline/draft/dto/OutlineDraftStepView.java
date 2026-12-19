package com.masterypath.learning.outline.draft.dto;

public record OutlineDraftStepView(
        Long id,
        int stepIndex,
        String type,
        String title,
        String content,
        String createdAt) {
}

package com.masterypath.learning.outline.draft.dto;

import com.masterypath.learning.outline.OutlinePlan;
import com.masterypath.learning.outline.draft.domain.ClarifyQuestion;

import java.util.List;
import java.util.Map;

public record OutlineDraftView(
        String id,
        String pathId,
        String status,
        int stepCount,
        int maxSteps,
        Map<String, String> responses,
        List<ClarifyQuestion> pendingQuestions,
        OutlinePlan plan,
        String revisionRequest,
        String stopReason,
        List<OutlineDraftStepView> steps) {
}

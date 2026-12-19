package com.masterypath.coach.dto;

import com.masterypath.learning.dto.QuestionCard;
import com.masterypath.learning.dto.QuestionHistoryView.AttemptView;

import java.util.List;

public record CoachRunView(
        String id,
        String pathId,
        String knowledgePointId,
        String knowledgePointTitle,
        String sessionId,
        String status,
        String goal,
        double masteryStart,
        double masteryTarget,
        double masteryCurrent,
        int stepCount,
        int maxSteps,
        int consecutiveFailures,
        String stopReason,
        QuestionCard pendingQuestion,
        AttemptView pendingAttempt,
        List<CoachStepView> steps) {
}

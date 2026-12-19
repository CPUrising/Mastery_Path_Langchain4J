package com.masterypath.coach.planning;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.masterypath.agent.AgentDecision;
import com.masterypath.learning.dto.QuestionDraft;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CoachDecision(
        String action,
        String reason,
        String explanation,
        String query,
        String hint,
        QuestionDraft question,
        String summary) implements AgentDecision {
}

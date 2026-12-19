package com.masterypath.learning.outline.draft.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.masterypath.agent.AgentDecision;
import com.masterypath.learning.outline.OutlinePlan;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OutlineDraftDecision(
        String action,
        String reason,
        List<ClarifyQuestion> questions,
        OutlinePlan plan) implements AgentDecision {
}

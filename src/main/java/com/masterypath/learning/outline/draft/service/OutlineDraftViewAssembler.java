package com.masterypath.learning.outline.draft.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.learning.outline.OutlinePlan;
import com.masterypath.learning.outline.draft.domain.ClarifyQuestion;
import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.dto.OutlineDraftStepView;
import com.masterypath.learning.outline.draft.dto.OutlineDraftView;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 把大纲草稿实体组装成前端视图。 */
@Component
@RequiredArgsConstructor
public class OutlineDraftViewAssembler {

    private final ObjectMapper objectMapper;
    private final OutlineDraftRunStore runStore;

    public OutlineDraftView assemble(OutlineDraftRun run) {
        Map<String, String> responses = parse(run.getResponsesJson(),
                new TypeReference<Map<String, String>>() { }, Map.of());
        List<ClarifyQuestion> questions = parse(run.getPendingQuestionsJson(),
                new TypeReference<List<ClarifyQuestion>>() { }, List.of());
        OutlinePlan plan = parse(run.getPlanJson(), new TypeReference<OutlinePlan>() { }, null);
        List<OutlineDraftStepView> steps = runStore.steps(run.getId()).stream()
                .map(step -> new OutlineDraftStepView(step.getId(), step.getStepIndex(),
                        step.getType().name(), step.getTitle(), step.getContent(),
                        step.getCreatedAt()))
                .toList();
        return new OutlineDraftView(run.getId(), run.getPathId(), run.getStatus().name(),
                run.getStepCount(), run.getMaxSteps(), responses, questions, plan,
                run.getRevisionRequest(), run.getStopReason(), steps);
    }

    private <T> T parse(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            return fallback;
        }
    }
}

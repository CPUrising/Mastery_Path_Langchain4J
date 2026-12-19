package com.masterypath.learning.outline.draft.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.agent.AgentAction;
import com.masterypath.learning.outline.OutlinePlan;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;
import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStatus;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStepType;
import com.masterypath.learning.outline.draft.service.OutlineDraftRunStore;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 生成大纲草稿并暂停，等待学习者审阅、修改或确认。 */
@Component
@RequiredArgsConstructor
public class GenerateDraftAction implements AgentAction<OutlineDraftRun, OutlineDraftDecision> {

    private final OutlineDraftRunStore runStore;
    private final ObjectMapper objectMapper;

    @Override public String type() { return "GENERATE_DRAFT"; }
    @Override public boolean blocksForInput() { return true; }

    @Override
    public void execute(OutlineDraftRun run, OutlineDraftDecision decision) {
        OutlinePlan plan = decision.plan();
        String json;
        try {
            json = objectMapper.writeValueAsString(plan);
        } catch (Exception e) {
            throw new IllegalArgumentException("大纲草稿序列化失败", e);
        }
        run.setPlanJson(json);
        run.setPendingQuestionsJson(null);
        run.setRevisionRequest(null);
        run.setStatus(OutlineDraftStatus.WAITING_REVIEW);
        runStore.recordStep(run, OutlineDraftStepType.DRAFT, "生成大纲草稿",
                summary(plan));
        runStore.save(run);
    }

    private static String summary(OutlinePlan plan) {
        int modules = plan.modules().size();
        int points = plan.modules().stream()
                .mapToInt(module -> module.knowledgePoints() == null
                        ? 0 : module.knowledgePoints().size())
                .sum();
        return "共 " + modules + " 个模块、" + points + " 个知识点。";
    }
}

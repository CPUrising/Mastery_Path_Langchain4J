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

/** 按学习者的修改要求重写草稿，并暂停等待下一轮审阅。 */
@Component
@RequiredArgsConstructor
public class ReviseDraftAction implements AgentAction<OutlineDraftRun, OutlineDraftDecision> {

    private final OutlineDraftRunStore runStore;
    private final ObjectMapper objectMapper;

    @Override public String type() { return "REVISE_DRAFT"; }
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
        run.setRevisionRequest(null);
        run.setStatus(OutlineDraftStatus.WAITING_REVIEW);
        runStore.recordStep(run, OutlineDraftStepType.REVISE, "修改大纲",
                "已根据你的要求更新大纲：" + summary(plan));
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

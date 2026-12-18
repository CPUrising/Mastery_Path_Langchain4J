package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.tools.CoachMaterialSearch;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 检索动作：结果写入 MATERIAL step，下一轮模型可继续决策。 */
@Component
@RequiredArgsConstructor
public class SearchAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;
    private final CoachMaterialSearch search;

    @Override public String type() { return "SEARCH"; }
    @Override public boolean blocksForInput() { return false; }

    @Override
    public void execute(CoachRun run, CoachDecision decision) {
        runStore.recordStep(run, CoachStepType.MATERIAL, "检索资料",
                search.search(run, decision.query()), "neutral");
    }
}

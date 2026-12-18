package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.CoachText;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.planning.CoachDecision;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 讲解动作：讲解不需用户输入，记录后继续下一轮决策。 */
@Component
@RequiredArgsConstructor
public class ExplainAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;

    @Override public String type() { return "EXPLAIN"; }
    @Override public boolean blocksForInput() { return false; }

    @Override
    public void execute(CoachRun run, CoachDecision decision) {
        String text = CoachText.firstNonBlank(decision.explanation(), decision.reason(),
                "先理解这个概念，再继续练习。");
        runStore.recordStep(run, CoachStepType.EXPLAIN, "讲解", text, "neutral");
    }
}

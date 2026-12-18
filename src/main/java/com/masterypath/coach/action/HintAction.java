package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.CoachText;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.planning.CoachDecision;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 提示动作：不直接泄露答案。 */
@Component
@RequiredArgsConstructor
public class HintAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;

    @Override public String type() { return "HINT"; }
    @Override public boolean blocksForInput() { return false; }

    @Override
    public void execute(CoachRun run, CoachDecision decision) {
        String hint = CoachText.firstNonBlank(decision.hint(), decision.reason(),
                "先回到定义中的成立条件，再判断哪个选项不符合。");
        runStore.recordStep(run, CoachStepType.HINT, "提示", hint, "warn");
    }
}

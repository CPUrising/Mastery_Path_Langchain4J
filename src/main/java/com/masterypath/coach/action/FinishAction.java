package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.CoachText;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.service.CoachRunStore;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 结束动作：写入完成步骤并切换到 COMPLETED。 */
@Component
@RequiredArgsConstructor
public class FinishAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;

    @Override public String type() { return "FINISH"; }
    @Override public boolean blocksForInput() { return true; }

    @Override
    public void execute(CoachRun run, CoachDecision decision) {
        String reason = CoachText.firstNonBlank(decision.summary(), decision.reason(),
                "本次教练结束。");
        run.setStatus(CoachStatus.COMPLETED);
        run.setStopReason(reason);
        run.setPendingQuestionId(null);
        runStore.recordStep(run, CoachStepType.FINISH, "完成", reason, "done");
    }
}

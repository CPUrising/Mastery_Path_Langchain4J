package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.tools.CoachMistakeReader;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 错题回顾动作。 */
@Component
@RequiredArgsConstructor
public class ReviewMistakesAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;
    private final CoachMistakeReader reader;

    @Override public String type() { return "REVIEW_MISTAKES"; }
    @Override public boolean blocksForInput() { return false; }

    @Override
    public void execute(CoachRun run, CoachDecision decision) {
        runStore.recordStep(run, CoachStepType.MISTAKE, "错题回顾",
                reader.review(run), "warn");
    }
}

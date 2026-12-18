package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.coach.tools.CoachQuestionFactory;
import com.masterypath.learning.entity.Question;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 出题动作：落库并切换到 WAITING_ANSWER，循环暂停等待用户作答。 */
@Component
@RequiredArgsConstructor
public class CreateQuestionAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;
    private final CoachQuestionFactory factory;

    @Override public String type() { return "CREATE_QUESTION"; }
    @Override public boolean blocksForInput() { return true; }

    @Override
    public void execute(CoachRun run, CoachDecision decision) {
        Question question = factory.create(run, decision.question());
        runStore.recordStep(run, CoachStepType.QUESTION, "出题",
                question.getPrompt(), "neutral");
        run.setPendingQuestionId(question.getId());
        run.setStatus(CoachStatus.WAITING_ANSWER);
    }
}

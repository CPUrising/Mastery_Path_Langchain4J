package com.masterypath.coach.action;

import com.masterypath.agent.AgentAction;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.learning.service.LearningService;
import com.masterypath.learning.entity.Question;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 出题动作：落库并切换到 WAITING_ANSWER，循环暂停等待用户作答。 */
@Component
@RequiredArgsConstructor
public class CreateQuestionAction implements AgentAction<CoachRun, CoachDecision> {
    private final CoachRunStore runStore;
    private final LearningService learningService;

    @Override public String type() { return "CREATE_QUESTION"; }
    @Override public boolean blocksForInput() { return true; }

    @Override
    @Transactional
    public void execute(CoachRun run, CoachDecision decision) {
        Question question = learningService.createQuestion(run.getSessionId(), decision.question());
        run.setPendingQuestionId(question.getId());
        run.setStatus(CoachStatus.WAITING_ANSWER);
        runStore.recordStep(run, CoachStepType.QUESTION, "出题",
                question.getPrompt(), "neutral");
    }
}

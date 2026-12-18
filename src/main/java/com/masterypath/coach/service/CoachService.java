package com.masterypath.coach.service;

import com.masterypath.agent.AgentLoop;
import com.masterypath.coach.CoachText;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.coach.domain.CoachStepType;
import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.dto.CoachStartRequest;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.learning.dto.SessionView;
import com.masterypath.learning.entity.KnowledgePoint;
import com.masterypath.learning.entity.QuestionAttempt;
import com.masterypath.learning.repository.QuestionAttemptRepository;
import com.masterypath.learning.service.LearningService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CoachService {
    private static final double TARGET_MASTERY = 0.8;
    private static final int MAX_STEPS = 12;
    private static final int MAX_CONSECUTIVE_FAILURES = 3;

    private final CoachRunStore runStore;
    private final CoachTargetResolver targetResolver;
    private final LearningService learningService;
    private final CoachViewAssembler viewAssembler;
    private final QuestionAttemptRepository attemptRepository;
    private final AgentLoop<CoachRun, CoachDecision> loop;

    public CoachRunView start(CoachStartRequest request) {
        String pathId = request.pathId().strip();
        String knowledgePointId = request.knowledgePointId().strip();
        CoachTargetResolver.Target target = targetResolver.resolve(pathId, knowledgePointId);

        Optional<CoachRun> active = runStore.findActive(pathId, knowledgePointId);
        if (active.isPresent()) return viewAssembler.assemble(active.get());

        SessionView session = learningService.createSession(pathId, "coach", knowledgePointId);
        CoachRun run = runStore.create(pathId, knowledgePointId, session.id(),
                "掌握「" + target.point().getTitle() + "」",
                target.point().getMastery(), TARGET_MASTERY, MAX_STEPS);
        loop.advance(run);
        return viewAssembler.assemble(run);
    }

    public CoachRunView view(String runId) { return viewAssembler.assemble(runStore.require(runId)); }

    public CoachRunView advance(String runId) {
        CoachRun run = runStore.require(runId);
        if (run.getStatus().isTerminal()) return viewAssembler.assemble(run);

        if (run.getStatus() == CoachStatus.WAITING_ANSWER) {
            String qId = run.getPendingQuestionId();
            if (qId == null || qId.isBlank()) {
                run.setStatus(CoachStatus.RUNNING);
                runStore.save(run);
            } else {
                QuestionAttempt attempt = attemptRepository
                        .findFirstByQuestionIdOrderByIdDesc(qId).orElse(null);
                if (attempt == null) return viewAssembler.assemble(run);
                KnowledgePoint point = targetResolver.findPoint(run.getKnowledgePointId()).orElse(null);
                double mastery = point == null ? 0.0 : point.getMastery();
                String content = "你的答案：" + CoachText.truncate(attempt.getAnswer(), 200)
                        + " · 判分：" + attempt.getResult()
                        + " · 当前掌握度：" + CoachText.pct(mastery) + "%";
                runStore.recordStep(run, CoachStepType.OBSERVATION, "作答结果", content,
                        CoachText.toneOf(attempt.getResult()));
                run.setConsecutiveFailures("correct".equals(attempt.getResult())
                        ? 0 : run.getConsecutiveFailures() + 1);
                run.setPendingQuestionId(null);
                run.setStatus(CoachStatus.RUNNING);
                runStore.save(run);

                if (mastery >= run.getMasteryTarget()) {
                    runStore.complete(run, "已达到掌握目标（" + CoachText.pct(mastery) + "%）。");
                    return viewAssembler.assemble(run);
                }
                if (run.getConsecutiveFailures() >= MAX_CONSECUTIVE_FAILURES) {
                    runStore.stop(run, "连续 " + MAX_CONSECUTIVE_FAILURES + " 次未答对，建议先复习资料。");
                    return viewAssembler.assemble(run);
                }
            }
        }
        loop.advance(run);
        return viewAssembler.assemble(run);
    }

    public CoachRunView stop(String runId) {
        CoachRun run = runStore.require(runId);
        if (!run.getStatus().isTerminal()) runStore.stop(run, "用户停止。");
        return viewAssembler.assemble(run);
    }
}

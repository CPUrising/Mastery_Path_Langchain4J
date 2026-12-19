package com.masterypath.coach.service;

import com.masterypath.coach.CoachText;
import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.coach.domain.CoachStepType;

import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStep;
import com.masterypath.coach.repository.CoachRunRepository;
import com.masterypath.coach.repository.CoachStepRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

/**
 * run / step 的持久化与终态流转。
 *
 * <p>只负责“怎么写库”，不负责决策。编排逻辑在 {@link CoachService}。
 */
@Component
@RequiredArgsConstructor
public class CoachRunStore {

    private static final List<CoachStatus> ACTIVE_STATUSES =
            List.of(CoachStatus.RUNNING, CoachStatus.WAITING_ANSWER, CoachStatus.WAITING_REVIEW);

    private final CoachRunRepository runRepository;
    private final CoachStepRepository stepRepository;

    /** 同一个知识点只复用进行中的 run。 */
    public Optional<CoachRun> findActive(String pathId, String knowledgePointId) {
        return runRepository.findFirstByPathIdAndKnowledgePointIdAndStatusInOrderByCreatedAtDesc(
                pathId, knowledgePointId, ACTIVE_STATUSES);
    }

    public Optional<CoachRun> findLatest(String pathId, String knowledgePointId) {
        return runRepository.findFirstByPathIdAndKnowledgePointIdOrderByCreatedAtDescIdDesc(
                pathId, knowledgePointId);
    }

    public Optional<CoachRun> findBySession(String sessionId) {
        return runRepository.findFirstBySessionIdOrderByCreatedAtDescIdDesc(sessionId);
    }

    public CoachRun require(String runId) {
        return runRepository.findById(runId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "coach run not found: " + runId));
    }

    public CoachRun create(String pathId, String knowledgePointId, String sessionId,
                           String goal, double masteryStart, double masteryTarget,
                           int maxSteps) {
        CoachRun run = CoachRun.create(pathId, knowledgePointId, sessionId, goal,
                masteryStart, masteryTarget, maxSteps);
        return runRepository.save(run);
    }

    public List<CoachStep> steps(String runId) {
        return stepRepository.findByRunIdOrderByStepIndexAsc(runId);
    }

    /** 普通状态变更；同时刷新 updated_at。 */
    public void save(CoachRun run) {
        run.setUpdatedAt(CoachText.now());
        runRepository.save(run);
    }

    /**
     * 追加一条步骤，并让 run 的 step_count 加一。
     *
     * <p>step_index 使用写入前的 step_count，所以从 0 开始严格递增。
     */
    public void recordStep(CoachRun run, CoachStepType type, String title,
                           String content, String tone) {
        CoachStep step = CoachStep.of(run.getId(), run.getStepCount(), type, title,
                content == null ? "" : content, tone);
        stepRepository.save(step);
        run.setStepCount(run.getStepCount() + 1);
        save(run);
    }

    /** 正常完成：写 FINISH 步骤，run 进入 COMPLETED。 */
    public void complete(CoachRun run, String reason) {
        run.setStatus(CoachStatus.COMPLETED);
        run.setStopReason(reason);
        run.setPendingQuestionId(null);
        recordStep(run, CoachStepType.FINISH, "完成", reason, "done");
        capStepCount(run);
        save(run);
    }

    /** 非正常停止：写 FINISH 步骤，run 进入 STOPPED。 */
    public void stop(CoachRun run, String reason) {
        run.setStatus(CoachStatus.STOPPED);
        run.setStopReason(reason);
        run.setPendingQuestionId(null);
        recordStep(run, CoachStepType.FINISH, "已停止", reason, "warn");
        capStepCount(run);
        save(run);
    }

    /** 执行失败：写 ERROR 步骤，run 进入 FAILED。 */
    public void fail(CoachRun run, String message) {
        run.setStatus(CoachStatus.FAILED);
        run.setStopReason(message);
        run.setPendingQuestionId(null);
        recordStep(run, CoachStepType.ERROR, "出错", message, "error");
        capStepCount(run);
        save(run);
    }

    /** 终态步骤本身不把 step_count 顶到 max_steps 之外。 */
    private static void capStepCount(CoachRun run) {
        run.setStepCount(Math.min(run.getStepCount(), run.getMaxSteps()));
    }
}

package com.masterypath.learning.outline.draft.service;

import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStatus;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStep;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStepType;
import com.masterypath.learning.outline.draft.repository.OutlineDraftRunRepository;
import com.masterypath.learning.outline.draft.repository.OutlineDraftStepRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 大纲草稿 run / step 的持久化与终态流转。 */
@Component
@RequiredArgsConstructor
public class OutlineDraftRunStore {

    private static final List<OutlineDraftStatus> ACTIVE_STATUSES = List.of(
            OutlineDraftStatus.RUNNING,
            OutlineDraftStatus.WAITING_ANSWER,
            OutlineDraftStatus.WAITING_REVIEW);

    private final OutlineDraftRunRepository runRepository;
    private final OutlineDraftStepRepository stepRepository;

    public Optional<OutlineDraftRun> findActive(String pathId) {
        return runRepository.findFirstByPathIdAndStatusInOrderByCreatedAtDesc(
                pathId, ACTIVE_STATUSES);
    }

    public Optional<OutlineDraftRun> findLatest(String pathId) {
        return runRepository.findFirstByPathIdOrderByCreatedAtDesc(pathId);
    }

    public OutlineDraftRun require(String runId) {
        return runRepository.findById(runId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "outline draft not found: " + runId));
    }

    public OutlineDraftRun create(String pathId, int maxSteps) {
        return runRepository.save(OutlineDraftRun.create(pathId, maxSteps));
    }

    public List<OutlineDraftStep> steps(String runId) {
        return stepRepository.findByRunIdOrderByStepIndexAsc(runId);
    }

    public void save(OutlineDraftRun run) {
        run.setUpdatedAt(Instant.now().toString());
        runRepository.save(run);
    }

    public void recordStep(OutlineDraftRun run, OutlineDraftStepType type,
                           String title, String content) {
        OutlineDraftStep step = OutlineDraftStep.of(run.getId(), run.getStepCount(),
                type, title, content == null ? "" : content);
        stepRepository.save(step);
        run.setStepCount(run.getStepCount() + 1);
        save(run);
    }

    public void complete(OutlineDraftRun run, String reason) {
        run.setStatus(OutlineDraftStatus.COMPLETED);
        run.setStopReason(reason);
        run.setPendingQuestionsJson(null);
        run.setRevisionRequest(null);
        recordStep(run, OutlineDraftStepType.CONFIRM, "完成", reason);
        run.setStepCount(Math.min(run.getStepCount(), run.getMaxSteps()));
        save(run);
    }

    public void stop(OutlineDraftRun run, String reason) {
        run.setStatus(OutlineDraftStatus.STOPPED);
        run.setStopReason(reason);
        run.setPendingQuestionsJson(null);
        run.setRevisionRequest(null);
        recordStep(run, OutlineDraftStepType.STOPPED, "已停止", reason);
        run.setStepCount(Math.min(run.getStepCount(), run.getMaxSteps()));
        save(run);
    }

    public void fail(OutlineDraftRun run, String message) {
        run.setStatus(OutlineDraftStatus.FAILED);
        run.setStopReason(message);
        run.setPendingQuestionsJson(null);
        run.setRevisionRequest(null);
        recordStep(run, OutlineDraftStepType.ERROR, "出错", message);
        run.setStepCount(Math.min(run.getStepCount(), run.getMaxSteps()));
        save(run);
    }
}

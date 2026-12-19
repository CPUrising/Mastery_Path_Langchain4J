package com.masterypath.learning.outline.draft.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.agent.AgentLoop;
import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.entity.LearningPath;
import com.masterypath.learning.mapping.PathViewAssembler;
import com.masterypath.learning.outline.OutlinePlan;
import com.masterypath.learning.outline.OutlinePlanParser;
import com.masterypath.learning.outline.OutlineWriter;
import com.masterypath.learning.outline.draft.domain.ClarifyQuestion;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;
import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStatus;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStepType;
import com.masterypath.learning.outline.draft.dto.OutlineDraftView;
import com.masterypath.learning.outline.draft.dto.ReviseRequest;
import com.masterypath.learning.outline.draft.dto.SubmitAnswersRequest;
import com.masterypath.learning.repository.LearningModuleRepository;
import com.masterypath.learning.repository.LearningPathRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 大纲草稿会话服务：澄清 → 草稿 → 对话式修改 → 确认落库。
 * 模型决策和动作执行由通用 AgentLoop 驱动。
 */
@Service
@RequiredArgsConstructor
public class OutlineDraftService {

    private static final int MAX_STEPS = 8;

    private final OutlineDraftRunStore runStore;
    private final LearningPathRepository pathRepository;
    private final LearningModuleRepository moduleRepository;
    private final OutlinePlanParser planParser;
    private final OutlineWriter outlineWriter;
    private final PathViewAssembler pathViewAssembler;
    private final OutlineDraftViewAssembler viewAssembler;
    private final ObjectMapper objectMapper;
    private final AgentLoop<OutlineDraftRun, OutlineDraftDecision> loop;

    /** 启动或恢复当前路径的大纲草稿会话。 */
    public OutlineDraftView start(String pathId) {
        requirePath(pathId);
        if (moduleRepository.countByPathId(pathId) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "path already has a knowledge map");
        }
        Optional<OutlineDraftRun> active = runStore.findActive(pathId);
        if (active.isPresent()) {
            return viewAssembler.assemble(active.get());
        }
        OutlineDraftRun run = runStore.create(pathId, MAX_STEPS);
        loop.advance(run);
        return viewAssembler.assemble(run);
    }

    /** 查询当前路径最近一次草稿会话；没有则返回空。 */
    public Optional<OutlineDraftView> latest(String pathId) {
        requirePath(pathId);
        return runStore.findLatest(pathId).map(viewAssembler::assemble);
    }

    public OutlineDraftView view(String runId) {
        return viewAssembler.assemble(runStore.require(runId));
    }

    /** 提交澄清问题答案，合并进 responses 后继续生成草稿。 */
    public OutlineDraftView answer(String runId, SubmitAnswersRequest request) {
        OutlineDraftRun run = runStore.require(runId);
        if (run.getStatus() != OutlineDraftStatus.WAITING_ANSWER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "draft is not waiting for answers");
        }
        Map<String, String> incoming = request.answers() == null ? Map.of() : request.answers();
        Map<String, String> answers = incoming.entrySet().stream()
                .filter(e -> e.getValue() != null && !e.getValue().isBlank())
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().strip(),
                        (a, b) -> a, LinkedHashMap::new));
        if (answers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "answers must not be empty");
        }

        Map<String, String> merged = new LinkedHashMap<>(
                parseResponses(run.getResponsesJson()));
        merged.putAll(answers);
        try {
            run.setResponsesJson(objectMapper.writeValueAsString(merged));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "保存澄清回答失败", e);
        }
        String content = formatAnswers(answers, run.getPendingQuestionsJson());
        run.setPendingQuestionsJson(null);
        run.setStatus(OutlineDraftStatus.RUNNING);
        runStore.recordStep(run, OutlineDraftStepType.ANSWER, "补充需求", content);
        runStore.save(run);
        loop.advance(run);
        return viewAssembler.assemble(run);
    }

    /** 记录用户的修改要求，交给模型生成新一版草稿。 */
    public OutlineDraftView revise(String runId, ReviseRequest request) {
        OutlineDraftRun run = runStore.require(runId);
        if (run.getStatus() != OutlineDraftStatus.WAITING_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "draft is not ready for review");
        }
        if (run.getPlanJson() == null || run.getPlanJson().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "draft has no plan to revise");
        }
        String message = request.message().strip();
        run.setRevisionRequest(message);
        run.setStatus(OutlineDraftStatus.RUNNING);
        runStore.recordStep(run, OutlineDraftStepType.REVISION_REQUEST, "修改要求", message);
        runStore.save(run);
        loop.advance(run);
        return viewAssembler.assemble(run);
    }

    /** 确认草稿并写入正式模块 / 知识点表。 */
    public PathView confirm(String runId) {
        OutlineDraftRun run = runStore.require(runId);
        if (run.getStatus() != OutlineDraftStatus.WAITING_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "draft is not ready for review");
        }
        if (run.getPlanJson() == null || run.getPlanJson().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "draft has no plan to confirm");
        }
        LearningPath path = requirePath(run.getPathId());
        if (moduleRepository.countByPathId(path.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "path already has a knowledge map");
        }
        OutlinePlan plan;
        try {
            plan = planParser.parse(run.getPlanJson());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "draft plan is invalid: " + e.getMessage(), e);
        }
        outlineWriter.persist(path, plan);
        runStore.complete(run, "大纲已确认，已写入学习路径。");
        return pathViewAssembler.assemble(path);
    }

    public OutlineDraftView stop(String runId) {
        OutlineDraftRun run = runStore.require(runId);
        if (!run.getStatus().isTerminal()) {
            runStore.stop(run, "用户取消。");
        }
        return viewAssembler.assemble(run);
    }

    private LearningPath requirePath(String pathId) {
        return pathRepository.findById(pathId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "path not found: " + pathId));
    }

    private Map<String, String> parseResponses(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String formatAnswers(Map<String, String> answers, String pendingQuestionsJson) {
        Map<String, String> prompts = new LinkedHashMap<>();
        if (pendingQuestionsJson != null && !pendingQuestionsJson.isBlank()) {
            try {
                List<ClarifyQuestion> questions = objectMapper.readValue(
                        pendingQuestionsJson, new TypeReference<List<ClarifyQuestion>>() { });
                for (ClarifyQuestion question : questions) {
                    prompts.put(question.field(), question.prompt());
                }
            } catch (Exception ignored) {
            }
        }
        return answers.entrySet().stream()
                .map(entry -> prompts.getOrDefault(entry.getKey(), entry.getKey())
                        + "：" + entry.getValue())
                .collect(Collectors.joining("；"));
    }
}

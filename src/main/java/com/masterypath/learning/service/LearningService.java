package com.masterypath.learning.service;

import com.masterypath.learning.grading.GraderRegistry;
import com.masterypath.learning.grading.GradingDecision;
import com.masterypath.learning.mapping.LearningViewMapper;
import com.masterypath.learning.mapping.PathViewAssembler;
import com.masterypath.learning.mapping.QuestionCardMapper;
import com.masterypath.learning.policy.MasteryPolicy;
import com.masterypath.learning.policy.ReviewScheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.masterypath.learning.dto.*;
import com.masterypath.learning.entity.*;
import com.masterypath.learning.repository.*;

@Service
@RequiredArgsConstructor
public class LearningService {

    private static final Set<String> TYPES = Set.of("memory", "procedure", "concept", "design");
    private static final Set<String> MODES = Set.of("outline", "study", "review", "coach");

    private final LearningPathRepository pathRepository;
    private final LearningModuleRepository moduleRepository;
    private final KnowledgePointRepository knowledgePointRepository;
    private final LearningSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatAttachmentRepository chatAttachments;
    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository attemptRepository;
    private final PathLibraryRepository pathLibraryRepository;
    private final KnowledgeLibraryRepository knowledgeLibraryRepository;

    private final QuestionCardMapper questionCardMapper;
    private final LearningViewMapper viewMapper;
    private final PathViewAssembler pathViews;

    private final GraderRegistry graderRegistry;
    private final TransactionTemplate transactions;

    @Transactional
    public PathView createPath(String topic, String goal) {
        return createPath(topic, goal, List.of());
    }

    @Transactional
    public PathView createPath(String topic, String goal, List<String> libraryIds) {
        LearningPath path = pathRepository.save(LearningPath.create(topic.strip(), goal));
        if (libraryIds != null) {
            for (String libraryId : new LinkedHashSet<>(libraryIds)) {
                if (libraryId == null || libraryId.isBlank()) {
                    continue;
                }
                if (!knowledgeLibraryRepository.existsById(libraryId)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "library not found: " + libraryId);
                }
                pathLibraryRepository.save(PathLibrary.create(path.getId(), libraryId));
            }
        }
        return pathViews.assemble(path);
    }

    @Transactional(readOnly = true)
    public List<PathSummary> listPaths() {
        return pathRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(pathViews::summary)
                .toList();
    }

    @Transactional(readOnly = true)
    public PathView view(String pathId) {
        return pathViews.assemble(requirePath(pathId));
    }

    @Transactional
    public ModuleView addModule(String pathId, String title) {
        LearningPath path = requirePath(pathId);
        int order = (int) moduleRepository.countByPathId(pathId);
        LearningModule module = moduleRepository.save(
                LearningModule.create(pathId, title.strip(), order));
        path.touch();
        pathRepository.save(path);
        return viewMapper.toModuleView(module, List.of());
    }

    @Transactional
    public KnowledgePointView addKnowledgePoint(String moduleId, String title, String type) {
        if (!TYPES.contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "type must be one of: memory, procedure, concept, design");
        }
        LearningModule module = moduleRepository.findById(moduleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "module not found: " + moduleId));
        LearningPath path = requirePath(module.getPathId());
        KnowledgePoint point = knowledgePointRepository.save(
                KnowledgePoint.create(moduleId, title.strip(), type));
        path.touch();
        pathRepository.save(path);
        return viewMapper.toKnowledgePointView(point);
    }

    @Transactional
    public SessionView createSession(String pathId, String mode, String knowledgePointId) {
        requirePath(pathId);
        String normalized = mode == null || mode.isBlank() ? "study" : mode.strip().toLowerCase();
        if (!MODES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "mode must be one of: outline, study, review");
        }
        String resolvedKnowledgePointId = validateKnowledgePoint(pathId, knowledgePointId);
        if (resolvedKnowledgePointId == null) {
            LearningTargetView next = nextTarget(pathId);
            resolvedKnowledgePointId = next == null ? null : next.knowledgePointId();
        }
        if (resolvedKnowledgePointId != null) {
            LearningSession existing = sessionRepository
                    .findFirstByPathIdAndKnowledgePointIdAndModeOrderByCreatedAtDesc(
                            pathId, resolvedKnowledgePointId, normalized)
                    .orElse(null);
            if (existing != null) {
                return viewMapper.toSessionView(existing);
            }
        }
        LearningSession session = sessionRepository.save(
                LearningSession.create(pathId, normalized, "", resolvedKnowledgePointId));
        return viewMapper.toSessionView(session);
    }

    @Transactional(readOnly = true)
    public SessionView requireSessionView(String sessionId) {
        return viewMapper.toSessionView(requireSession(sessionId));
    }

    public LearningSession requireSession(String sessionId) {
        return sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "session not found: " + sessionId));
    }

    /**
     * 旧会话可能没有绑定知识点（例如 Day 4 之前创建的会话）。
     * 下一轮对话前自动补上「当前最该学的点」，否则出题和判分无法归属。
     */
    @Transactional
    public void ensureSessionKnowledgePoint(String sessionId) {
        LearningSession session = requireSession(sessionId);
        if (session.getKnowledgePointId() != null && !session.getKnowledgePointId().isBlank()) {
            return;
        }
        LearningTargetView next = nextTarget(session.getPathId());
        if (next == null) {
            return;
        }
        session.setKnowledgePointId(next.knowledgePointId());
        session.setUpdatedAt(Instant.now().toString());
        sessionRepository.save(session);
    }

    @Transactional(readOnly = true)
    public List<MessageView> history(String sessionId) {
        requireSession(sessionId);
        var attachments = chatAttachments.listMetadata(sessionId).stream()
                .collect(Collectors.groupingBy(ChatAttachmentRepository.AttachmentSummary::getMessageId,
                        Collectors.mapping(file -> new AttachmentView(file.getId(), file.getFilename(), file.getContentType()),
                                Collectors.toList())));
        return messageRepository.findBySessionIdOrderByIdAsc(sessionId).stream()
                .map(message -> viewMapper.toMessageView(message, attachments.getOrDefault(message.getId(), List.of())))
                .toList();
    }

    /** 持久化完整聊天记录；模型上下文由 Redis ChatMemoryStore 单独维护。 */
    @Transactional
    public void recordConversationTurn(String sessionId, String question, String reply) {
        recordConversationTurn(sessionId, question, reply, List.of());
    }

    @Transactional
    public List<AttachmentView> recordConversationTurn(String sessionId, String question, String reply,
                                                        List<ChatAttachment> attachments) {
        ChatMessage message = messageRepository.save(ChatMessage.of(sessionId, "user", question));
        for (int position = 0; position < attachments.size(); position++) {
            attachments.get(position).attachTo(message, position);
        }
        chatAttachments.saveAll(attachments);
        messageRepository.save(ChatMessage.of(sessionId, "assistant", reply));
        return attachments.stream()
                .map(file -> new AttachmentView(file.getId(), file.getFilename(), file.getContentType()))
                .toList();
    }

    /** 给导师的运行时上下文：路径、当前模块、当前知识点与掌握度。 */
    @Transactional(readOnly = true)
    public String sessionContext(String sessionId) {
        LearningSession session = requireSession(sessionId);
        LearningPath path = requirePath(session.getPathId());
        String goal = path.getGoal() == null || path.getGoal().isBlank()
                ? "未指定" : path.getGoal();
        String base = "学习路径：" + path.getTopic() + "；目标：" + goal + "。";
        if (session.getKnowledgePointId() == null || session.getKnowledgePointId().isBlank()) {
            return base + " 当前未绑定具体知识点，请围绕路径目标引导。";
        }
        KnowledgePoint point = knowledgePointRepository
                .findById(session.getKnowledgePointId()).orElse(null);
        if (point == null) {
            return base + " 当前知识点已不存在。";
        }
        LearningModule module = moduleRepository.findById(point.getModuleId()).orElse(null);
        return base + " 当前模块：" + (module == null ? "未知" : module.getTitle())
                + "；当前知识点：" + point.getTitle()
                + "；类型：" + point.getType()
                + "；掌握度：" + Math.round(point.getMastery() * 100) + "%。";
    }

    /** 下一个要学的知识点：未掌握中掌握度最低的那个。 */
    @Transactional(readOnly = true)
    public LearningTargetView nextTarget(String pathId) {
        requirePath(pathId);
        LearningTargetView best = null;
        for (LearningModule module : moduleRepository.findByPathIdOrderBySortOrderAsc(pathId)) {
            for (KnowledgePoint point : knowledgePointRepository
                    .findByModuleIdOrderByCreatedAtAsc(module.getId())) {
                if (point.isMastered()) {
                    continue;
                }
                if (best == null || point.getMastery() < best.mastery()) {
                    best = viewMapper.toLearningTargetView(module, point);
                }
            }
        }
        return best;
    }

    /** 已到复习时间的知识点，按到期时间从早到晚。 */
    @Transactional(readOnly = true)
    public List<LearningTargetView> reviewTargets(String pathId) {
        requirePath(pathId);
        Instant now = Instant.now();
        List<LearningTargetView> targets = new java.util.ArrayList<>();
        for (LearningModule module : moduleRepository.findByPathIdOrderBySortOrderAsc(pathId)) {
            for (KnowledgePoint point : knowledgePointRepository
                    .findByModuleIdOrderByCreatedAtAsc(module.getId())) {
                if (ReviewScheduler.isDue(point.getReviewDueAt(), now)) {
                    targets.add(viewMapper.toLearningTargetView(module, point));
                }
            }
        }
        targets.sort(java.util.Comparator.comparing(target -> Instant.parse(target.reviewDueAt())));
        return targets;
    }

    @Transactional
    public Question createQuestion(String sessionId, String type,
                                   String prompt, String optionsJson, String expectedAnswer,
                                   String explanation) {
        LearningSession session = requireSession(sessionId);
        QuestionDraft draft;
        try {
            draft = new QuestionDraft(type, prompt, questionCardMapper.options(optionsJson), expectedAnswer, explanation);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
        return saveQuestion(session, draft);
    }

    @Transactional
    public Question createQuestion(String sessionId, QuestionDraft draft) {
        return saveQuestion(requireSession(sessionId), draft);
    }

    private Question saveQuestion(LearningSession session, QuestionDraft draft) {
        String resolvedKnowledgePointId = validateKnowledgePoint(
                session.getPathId(), session.getKnowledgePointId());
        if (resolvedKnowledgePointId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "question needs a knowledge point; start a session from a knowledge point");
        }
        return questionRepository.save(Question.create(session.getPathId(), session.getId(),
                resolvedKnowledgePointId, draft.type(), draft.prompt(), questionCardMapper.optionsJson(draft.options()),
                draft.expectedAnswer(), draft.explanation()));
    }

    @Transactional(readOnly = true)
    public QuestionCard latestUnansweredQuestion(String sessionId) {
        requireSession(sessionId);
        for (Question question : questionRepository.findBySessionIdOrderByCreatedAtDesc(sessionId)) {
            if (!attemptRepository.existsByQuestionId(question.getId())) {
                return questionCardMapper.toCard(question);
            }
        }
        return null;
    }

    /** 会话里的题目历史：已答题带判分结果，未答题不带答案。 */
    @Transactional(readOnly = true)
    public List<QuestionHistoryView> questionHistory(String sessionId) {
        requireSession(sessionId);
        List<QuestionHistoryView> history = new java.util.ArrayList<>();
        for (Question question : questionRepository
                .findBySessionIdOrderByCreatedAtAsc(sessionId)) {
            QuestionAttempt attempt = attemptRepository
                    .findFirstByQuestionIdOrderByIdDesc(question.getId()).orElse(null);
            QuestionHistoryView.AttemptView attemptView = attempt == null ? null
                    : new QuestionHistoryView.AttemptView(
                            attempt.getAnswer(), attempt.getResult(), attempt.explanationFor(question));
            history.add(new QuestionHistoryView(question.getId(), question.getType(),
                    question.getPrompt(), questionCardMapper.options(question.getOptionsJson()),
                    question.getCreatedAt(), attemptView));
        }
        return history;
    }

    public AttemptResult submitAnswer(String sessionId, String questionId, String answer) {
        EvaluatedAnswer evaluated = evaluateAnswer(sessionId, questionId, answer);
        return transactions.execute(transaction -> recordAnswer(evaluated));
    }

    public record EvaluatedAnswer(String sessionId, String questionId, String answer, GradingDecision decision) {}

    // 判分可能调用远端模型，写事务在模型返回后才开始。
    public EvaluatedAnswer evaluateAnswer(String sessionId, String questionId, String answer) {
        Question question = requireQuestionInSession(sessionId, questionId);
        return new EvaluatedAnswer(sessionId, questionId, answer, graderRegistry.grade(question, answer));
    }

    @Transactional
    public AttemptResult recordAnswer(EvaluatedAnswer evaluated) {
        String questionId = evaluated.questionId();
        Question question = requireQuestionInSession(evaluated.sessionId(), questionId);
        GradingDecision decision = evaluated.decision();
        KnowledgePoint knowledgePoint = question.getKnowledgePointId() == null
                || question.getKnowledgePointId().isBlank()
                ? null : knowledgePointRepository.findById(question.getKnowledgePointId()).orElse(null);
        if (knowledgePoint == null) {
            // 旧题没有归属时，退回会话当前绑定的知识点，并把题目补上归属。
            String sessionPointId = requireSession(evaluated.sessionId()).getKnowledgePointId();
            if (sessionPointId != null && !sessionPointId.isBlank()) {
                knowledgePoint = knowledgePointRepository.findById(sessionPointId).orElse(null);
                if (decision.isGraded() && knowledgePoint != null) {
                    question.setKnowledgePointId(sessionPointId);
                    questionRepository.save(question);
                }
            }
        }

        if (!decision.isGraded()) {
            double current = knowledgePoint == null ? 0.0 : knowledgePoint.getMastery();
            return new AttemptResult(questionId, decision.result(), false, decision.reason(), current);
        }

        QuestionAttempt attempt = attemptRepository.save(QuestionAttempt.of(questionId,
                evaluated.answer(), decision.result(), decision.grader(), decision.feedback()));

        double masteryAfter = knowledgePoint == null ? 0.0 : knowledgePoint.getMastery();
        if (knowledgePoint != null) {
            MasteryPolicy.Update update = MasteryPolicy.apply(
                    knowledgePoint.getMastery(), decision.result());
            Instant now = Instant.now();
            var previous = new ReviewScheduler.Schedule(knowledgePoint.getEaseFactor(),
                    knowledgePoint.getIntervalDays(), knowledgePoint.getRepetitions(), knowledgePoint.getReviewDueAt());
            var schedule = ReviewScheduler.afterAttempt(knowledgePoint.isMastered(), update.mastered(),
                    previous, decision.result(), now);
            knowledgePoint.setMastery(update.mastery());
            knowledgePoint.setMastered(update.mastered());
            knowledgePoint.setEaseFactor(schedule.easeFactor());
            knowledgePoint.setIntervalDays(schedule.intervalDays());
            knowledgePoint.setRepetitions(schedule.repetitions());
            knowledgePoint.setReviewDueAt(schedule.reviewDueAt());

            knowledgePoint.setUpdatedAt(now.toString());
            knowledgePointRepository.save(knowledgePoint);
            masteryAfter = update.mastery();
        }
        return new AttemptResult(questionId, decision.result(),
                "correct".equals(decision.result()), attempt.explanationFor(question), masteryAfter);
    }

    private Question requireQuestionInSession(String sessionId, String questionId) {
        return questionRepository.findById(questionId)
                .filter(question -> sessionId.equals(question.getSessionId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "question not found in session: " + questionId));
    }

    private LearningPath requirePath(String pathId) {
        return pathRepository.findById(pathId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "path not found: " + pathId));
    }

    /** 空值允许；非空时必须存在且属于该路径。 */
    private String validateKnowledgePoint(String pathId, String knowledgePointId) {
        if (knowledgePointId == null || knowledgePointId.isBlank()) {
            return null;
        }
        KnowledgePoint point = knowledgePointRepository.findById(knowledgePointId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "knowledge point not found: " + knowledgePointId));
        LearningModule module = moduleRepository.findById(point.getModuleId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "module not found: " + point.getModuleId()));
        if (!pathId.equals(module.getPathId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "knowledge point does not belong to path: " + pathId);
        }
        return point.getId();
    }
}

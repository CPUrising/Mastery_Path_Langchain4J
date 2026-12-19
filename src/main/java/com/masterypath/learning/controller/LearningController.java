package com.masterypath.learning.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import com.masterypath.chat.TutorMemoryNotifier;
import com.masterypath.coach.service.CoachService;
import com.masterypath.learning.dto.*;
import com.masterypath.learning.outline.OutlineService;
import com.masterypath.learning.service.LearningService;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class LearningController {

    private final LearningService learningService;
    private final OutlineService outlineService;
    private final TutorMemoryNotifier tutorMemoryNotifier;
    private final CoachService coachService;

    @PostMapping("/paths")
    public PathView createPath(@Valid @RequestBody CreatePathRequest request) {
        return learningService.createPath(request.topic(), request.goal(),
                request.libraryIds());
    }

    @PostMapping("/paths/{pathId}/outline/generate")
    public PathView generateOutline(@PathVariable String pathId) {
        return outlineService.generate(pathId);
    }

    @GetMapping("/paths")
    public List<PathSummary> listPaths() {
        return learningService.listPaths();
    }

    @GetMapping("/paths/{pathId}")
    public PathView getPath(@PathVariable String pathId) {
        return learningService.view(pathId);
    }

    @GetMapping("/paths/{pathId}/next")
    public ResponseEntity<LearningTargetView> nextTarget(@PathVariable String pathId) {
        LearningTargetView target = learningService.nextTarget(pathId);
        return target == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(target);
    }

    @GetMapping("/paths/{pathId}/review")
    public List<LearningTargetView> reviewTargets(@PathVariable String pathId) {
        return learningService.reviewTargets(pathId);
    }

    @PostMapping("/paths/{pathId}/modules")
    public ModuleView addModule(@PathVariable String pathId,
                                @Valid @RequestBody CreateModuleRequest request) {
        return learningService.addModule(pathId, request.title());
    }

    @PostMapping("/modules/{moduleId}/knowledge-points")
    public KnowledgePointView addKnowledgePoint(
            @PathVariable String moduleId,
            @Valid @RequestBody CreateKnowledgePointRequest request) {
        return learningService.addKnowledgePoint(moduleId, request.title(), request.type());
    }

    @PostMapping("/paths/{pathId}/sessions")
    public SessionView createSession(@PathVariable String pathId,
                                     @RequestBody(required = false) CreateSessionRequest request) {
        return learningService.createSession(pathId,
                request == null ? null : request.mode(),
                request == null ? null : request.knowledgePointId());
    }

    @GetMapping("/sessions/{sessionId}")
    public SessionView getSession(@PathVariable String sessionId) {
        return learningService.requireSessionView(sessionId);
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public List<MessageView> getMessages(@PathVariable String sessionId) {
        return learningService.history(sessionId);
    }

    @GetMapping("/sessions/{sessionId}/question")
    public ResponseEntity<QuestionCard> getLatestQuestion(@PathVariable String sessionId) {
        QuestionCard card = isCoachSession(sessionId) ? coachService.unansweredQuestion(sessionId)
                : learningService.latestUnansweredQuestion(sessionId);
        return card == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(card);
    }

    @GetMapping("/sessions/{sessionId}/questions")
    public List<QuestionHistoryView> getQuestionHistory(@PathVariable String sessionId) {
        return learningService.questionHistory(sessionId);
    }

    @PostMapping("/sessions/{sessionId}/questions/{questionId}/attempts")
    public AttemptResult submitAnswer(@PathVariable String sessionId,
                                      @PathVariable String questionId,
                                      @Valid @RequestBody AttemptRequest request) {
        if (isCoachSession(sessionId)) {
            return coachService.answerInSession(sessionId, questionId, request.answer());
        }
        AttemptResult result = learningService.submitAnswer(
                sessionId, questionId, request.answer());
        tutorMemoryNotifier.recordCardAttempt(sessionId, questionId, request.answer(), result);
        return result;
    }

    private boolean isCoachSession(String sessionId) {
        return "coach".equals(learningService.requireSession(sessionId).getMode());
    }
}

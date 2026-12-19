package com.masterypath.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.coach.service.CoachService;
import com.masterypath.learning.dto.QuestionCard;
import com.masterypath.learning.rag.KnowledgeDocumentService;
import com.masterypath.learning.service.LearningService;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.service.TokenStream;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final long STREAM_TIMEOUT_MS = Duration.ofMinutes(5).toMillis();

    private final TutorAssistant assistant;
    private final CoachAssistant coachAssistant;
    private final CoachService coachService;
    private final LearningService learningService;
    private final KnowledgeDocumentService documentService;
    private final ObjectMapper objectMapper;

    /**
     * 一轮对话：SSE 流式返回 token，结束后把 user / assistant 两条消息落库。
     *
     * <p>POST 不能用浏览器原生 EventSource，前端用 fetch + ReadableStream 读取。
     */
    @PostMapping(value = "/sessions/{sessionId}/turns",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter turn(@PathVariable String sessionId,
                           @Valid @RequestBody ChatRequest request) {
        boolean coach = "coach".equals(learningService.requireSession(sessionId).getMode());

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        StringBuilder answer = new StringBuilder();

        InvocationParameters parameters = new InvocationParameters();
        String context;
        if (coach) {
            CoachService.Conversation turn = coachService.conversationContext(sessionId, request.questionId());
            parameters.put(CoachToolProvider.CONVERSATION, turn);
            context = turn.context();
        } else {
            learningService.ensureSessionKnowledgePoint(sessionId);
            context = learningService.sessionContext(sessionId);
        }
        String reference = documentService.contextForSession(sessionId, request.message());
        TokenStream stream = coach
                ? coachAssistant.chat(sessionId, request.message(), context, reference, parameters)
                : assistant.chat(sessionId, request.message(), context, reference);
        stream
                .onPartialResponse(token -> {
                    answer.append(token);
                    send(emitter, "token", token);
                })
                .onCompleteResponse(response -> {
                    try {
                        CoachToolProvider.Result result = parameters.get(CoachToolProvider.RESULT);
                        String reply = result == null ? answer.toString() : result.reply();
                        if (result != null && result.run() != null) {
                            // 换题和对应的对话已在同一事务中保存。
                            send(emitter, "coachRun", objectMapper.writeValueAsString(result.run()));
                        } else {
                            learningService.recordConversationTurn(sessionId, request.message(), reply);
                        }
                        if (!coach) {
                            QuestionCard card = learningService.latestUnansweredQuestion(sessionId);
                            if (card != null) {
                                send(emitter, "question", objectMapper.writeValueAsString(card));
                            }
                        }
                        send(emitter, "done", reply);
                        emitter.complete();
                    } catch (Exception e) {
                        emitter.completeWithError(e);
                    }
                })
                .onError(error -> {
                    try {
                        send(emitter, "error", "模型暂时无法回答，请重试。");
                    } finally {
                        emitter.completeWithError(error);
                    }
                })
                .start();

        return emitter;
    }

    private static void send(SseEmitter emitter, String event, String data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

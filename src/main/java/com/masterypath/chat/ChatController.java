package com.masterypath.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.coach.service.CoachService;
import com.masterypath.learning.dto.QuestionCard;
import com.masterypath.learning.rag.KnowledgeDocumentService;
import com.masterypath.learning.repository.ChatAttachmentRepository;
import com.masterypath.learning.service.LearningService;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.service.TokenStream;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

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
    private final ChatUploads uploads;
    private final ChatAttachmentRepository attachments;

    /**
     * 一轮对话：SSE 流式返回 token，结束后把 user / assistant 两条消息落库。
     *
     * <p>POST 不能用浏览器原生 EventSource，前端用 fetch + ReadableStream 读取。
     */
    @PostMapping(value = "/sessions/{sessionId}/turns",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter turn(@PathVariable String sessionId,
                           @Valid @RequestBody ChatRequest request) {
        return reply(sessionId, request.message(), request.questionId(), List.of());
    }

    @PostMapping(value = "/sessions/{sessionId}/turns",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter turnWithFiles(@PathVariable String sessionId,
                                    @RequestParam(defaultValue = "") String message,
                                    @RequestParam(required = false) String questionId,
                                    @RequestParam(name = "files") List<MultipartFile> files) {
        if (message.length() > 4000 || (questionId != null && questionId.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "消息或题目 ID 超出长度限制。");
        }
        return reply(sessionId, message.strip(), questionId, files);
    }

    private SseEmitter reply(String sessionId, String message, String questionId, List<MultipartFile> files) {
        boolean coach = "coach".equals(learningService.requireSession(sessionId).getMode());
        if (!coach && !files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请在学习教练对话中发送附件。");
        }
        if (message.isBlank() && files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入消息或添加附件。");
        }
        ChatUploads.Prepared prepared = uploads.prepare(files);
        String prompt = message.isBlank() ? "请解读我上传的附件，说明看到了什么以及需要我确认的地方。" : message;

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        StringBuilder answer = new StringBuilder();

        InvocationParameters parameters = new InvocationParameters();
        if (!prepared.files().isEmpty()) parameters.put(ChatAttachmentAugmentor.ATTACHMENTS, prepared.content());
        String context;
        if (coach) {
            CoachService.Conversation turn = coachService.conversationContext(sessionId, questionId);
            parameters.put(CoachToolProvider.CONVERSATION, turn);
            context = turn.context();
        } else {
            learningService.ensureSessionKnowledgePoint(sessionId);
            context = learningService.sessionContext(sessionId);
        }
        String reference = documentService.contextForSession(sessionId, message);
        TokenStream stream = coach
                ? coachAssistant.chat(sessionId, prompt, context, reference, parameters)
                : assistant.chat(sessionId, prompt, context, reference);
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
                            var saved = learningService.recordConversationTurn(sessionId, message, reply, prepared.files());
                            if (!saved.isEmpty()) send(emitter, "attachments", objectMapper.writeValueAsString(saved));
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
                        send(emitter, "error", prepared.hasImage()
                                ? "图片答疑失败。请确认当前对话模型支持图片输入，或稍后重试。"
                                : "模型暂时无法回答，请重试。");
                    } finally {
                        emitter.completeWithError(error);
                    }
                })
                .start();

        return emitter;
    }

    @GetMapping("/sessions/{sessionId}/attachments/{attachmentId}")
    public ResponseEntity<byte[]> attachment(@PathVariable String sessionId, @PathVariable String attachmentId) {
        var attachment = attachments.findByIdAndMessageSessionId(attachmentId, sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到这个附件。"));
        boolean image = attachment.getContentType().startsWith("image/");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(attachment.getContentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, (image ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename(attachment.getFilename(), StandardCharsets.UTF_8).build().toString())
                .body(attachment.getBytes());
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    private static void send(SseEmitter emitter, String event, String data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

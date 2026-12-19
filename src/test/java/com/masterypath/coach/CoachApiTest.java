package com.masterypath.coach;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.planning.CoachPlanner;

import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.dto.CoachStepView;
import com.masterypath.learning.dto.AttemptResult;
import com.masterypath.learning.dto.KnowledgePointView;
import com.masterypath.learning.dto.ModuleView;
import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.dto.MessageView;
import com.masterypath.learning.dto.OptionView;
import com.masterypath.learning.dto.QuestionDraft;
import com.masterypath.learning.repository.KnowledgePointRepository;
import com.sun.net.httpserver.HttpServer;

import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import dev.langchain4j.store.memory.chat.InMemoryChatMemoryStore;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(CoachApiTest.MemoryConfig.class)
class CoachApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicReference<String> LAST_CHAT = new AtomicReference<>();
    private static final String REQUEST_REPLACEMENT = "这题太抽象，换一道有具体数字的题";
    private static final HttpServer CHAT_MODEL = startChatModel();

    @TestConfiguration
    static class MemoryConfig {

        @Bean
        @Primary
        ChatMemoryStore testChatMemoryStore() {
            return new InMemoryChatMemoryStore();
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:file:coach-api-test?mode=memory&cache=shared");
        registry.add("langchain4j.open-ai.streaming-chat-model.api-key", () -> "test-key");
        registry.add("langchain4j.open-ai.streaming-chat-model.base-url",
                () -> "http://127.0.0.1:" + CHAT_MODEL.getAddress().getPort() + "/v1");
    }

    @AfterAll
    static void stopChatModel() {
        CHAT_MODEL.stop(0);
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    KnowledgePointRepository points;

    @MockitoBean
    CoachPlanner planner;

    @Test
    void coachPausesForAnswerThenFinishes() {
        PathView path = rest.postForObject("/api/paths",
                Map.of("topic", "教练测试", "goal", "验证循环"), PathView.class);
        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "教练模块"), ModuleView.class);
        KnowledgePointView point = rest.postForObject(
                "/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "教练知识点", "type", "concept"), KnowledgePointView.class);

        when(planner.decide(anyString())).thenReturn(
                new CoachDecision("EXPLAIN", "先讲解", "先理解概念。", null, null, null, null),
                choiceQuestion(),
                new CoachDecision("FINISH", "结束", null, null, null, null, "本次教练完成。"));

        CoachRunView started = rest.postForObject("/api/coach/runs",
                Map.of("pathId", path.id(), "knowledgePointId", point.id()),
                CoachRunView.class);

        assertThat(started.status()).isEqualTo("WAITING_ANSWER");
        assertThat(started.pendingQuestion()).isNotNull();
        assertThat(started.steps()).extracting(CoachStepView::type)
                .contains("EXPLAIN", "QUESTION");

        AttemptResult attempt = rest.postForObject(
                "/api/sessions/" + started.sessionId() + "/questions/"
                        + started.pendingQuestion().id() + "/attempts",
                Map.of("answer", "B"), AttemptResult.class);
        assertThat(attempt.result()).isEqualTo("correct");

        CoachRunView advanced = rest.postForObject(
                "/api/coach/runs/" + started.id() + "/advance",
                Map.of(), CoachRunView.class);

        assertThat(advanced.status()).isEqualTo("COMPLETED");
        assertThat(advanced.steps()).extracting(CoachStepView::type)
                .contains("OBSERVATION", "FINISH");
    }

    @Test
    void coachCanSearchReviewAndHint() {
        PathView path = rest.postForObject("/api/paths",
                Map.of("topic", "教练工具测试", "goal", "验证检索/错题/提示"), PathView.class);
        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "工具模块"), ModuleView.class);
        KnowledgePointView point = rest.postForObject(
                "/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "工具知识点", "type", "concept"), KnowledgePointView.class);

        when(planner.decide(anyString())).thenReturn(
                new CoachDecision("SEARCH", "查资料", null, "斜率", null, null, null),
                new CoachDecision("REVIEW_MISTAKES", "看错题", null, null, null, null, null),
                new CoachDecision("HINT", "给提示", null, null, "先看成立条件", null, null),
                choiceQuestion());

        CoachRunView started = rest.postForObject("/api/coach/runs",
                Map.of("pathId", path.id(), "knowledgePointId", point.id()),
                CoachRunView.class);

        assertThat(started.status()).isEqualTo("WAITING_ANSWER");
        assertThat(started.steps()).extracting(CoachStepView::type)
                .contains("MATERIAL", "MISTAKE", "HINT", "QUESTION");
    }

    @Test
    void coachChatsBeforeAndAfterGradingAndReplacesOnlyTheCurrentQuestion() {
        assertThat(rest.getForObject("/", String.class)).contains("/coach-learning.js", "教练学习")
                .doesNotContain("function startLearning(");
        assertThat(rest.getForEntity("/coach-learning.js", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        PathView path = rest.postForObject("/api/paths", Map.of("topic", "加法"), PathView.class);
        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "进位"), ModuleView.class);
        KnowledgePointView point = rest.postForObject("/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "进位加法", "type", "procedure"), KnowledgePointView.class);
        when(planner.decide(anyString())).thenReturn(
                shortQuestion("原题：十进制的进位是怎么回事？", "FIRST-ANSWER"),
                new CoachDecision("FINISH", "结束", null, null, null, null, "本轮结束。"));
        when(planner.replaceQuestion(anyString(), eq("请给一题具体的例子")))
                .thenReturn(shortQuestion("新题：十九加几等于二十？", "SECOND-ANSWER"));

        CoachRunView started = rest.postForObject("/api/coach/runs",
                Map.of("pathId", path.id(), "knowledgePointId", point.id(), "defer", true),
                CoachRunView.class);
        String runUrl = "/api/coach/runs/" + started.id();
        assertThat(started.status()).isEqualTo("RUNNING");
        ask(started.sessionId(), "开始前可以解释一下这个知识点吗？");
        assertThat(LAST_CHAT.get()).doesNotContain("\"tools\"");
        assertThat(rest.getForObject(runUrl, CoachRunView.class).stepCount()).isZero();

        CoachRunView waiting = rest.postForObject(runUrl + "/advance", Map.of(), CoachRunView.class);
        String originalId = waiting.pendingQuestion().id();
        ask(started.sessionId(), "题目里的进位是什么意思？");
        assertThat(LAST_CHAT.get()).contains("原题：十进制的进位是怎么回事？")
                .contains("\"tools\"", "replaceQuestion")
                .doesNotContain("FIRST-ANSWER", "gradeAnswer");
        CoachRunView afterChat = rest.getForObject(runUrl, CoachRunView.class);
        assertThat(afterChat.status()).isEqualTo("WAITING_ANSWER");
        assertThat(afterChat.pendingQuestion().id()).isEqualTo(originalId);
        assertThat(afterChat.stepCount()).isEqualTo(waiting.stepCount());

        String chatUrl = "/api/chat/sessions/" + started.sessionId() + "/turns";
        when(planner.replaceQuestion(anyString(), eq(REQUEST_REPLACEMENT)))
                .thenReturn(shortQuestion("九加一等于几？", "TEN-ANSWER"));
        String response = rest.postForObject(chatUrl,
                Map.of("message", REQUEST_REPLACEMENT, "questionId", originalId), String.class);
        assertThat(response).contains("event:coachRun", "九加一等于几？", "event:done", "原题已作废")
                .doesNotContain("TEN-ANSWER");
        CoachRunView fromChat = rest.getForObject(runUrl, CoachRunView.class);
        assertThat(fromChat.stepCount()).isEqualTo(waiting.stepCount() + 1);
        assertThat(fromChat.pendingQuestion().id()).isNotEqualTo(originalId);
        assertThat(fromChat.masteryCurrent()).isEqualTo(waiting.masteryCurrent());
        assertThat(rest.postForEntity(runUrl + "/questions/" + originalId + "/attempts",
                Map.of("answer", "FIRST-ANSWER"), String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(rest.getForObject("/api/sessions/" + started.sessionId() + "/messages", MessageView[].class))
                .extracting(MessageView::content).containsOnlyOnce(REQUEST_REPLACEMENT);
        rest.postForObject(chatUrl, Map.of("message", REQUEST_REPLACEMENT, "questionId", originalId), String.class);
        assertThat(LAST_CHAT.get()).doesNotContain("\"tools\"");

        when(planner.replaceQuestion(anyString(), eq(REQUEST_REPLACEMENT)))
                .thenThrow(new IllegalArgumentException("生成失败"));
        String failed = rest.postForObject(chatUrl, Map.of("message", REQUEST_REPLACEMENT), String.class);
        assertThat(failed).contains("换题失败", "event:done").doesNotContain("event:coachRun");
        assertThat(rest.getForObject(runUrl, CoachRunView.class).pendingQuestion()).isEqualTo(fromChat.pendingQuestion());

        CoachRunView replaced = rest.postForObject(runUrl + "/questions/" + fromChat.pendingQuestion().id() + "/replace",
                Map.of("feedback", "请给一题具体的例子"), CoachRunView.class);
        assertThat(replaced.pendingQuestion().id()).isNotEqualTo(originalId);
        assertThat(replaced.pendingQuestion().prompt()).isEqualTo("新题：十九加几等于二十？");
        assertThat(rest.postForEntity("/api/sessions/" + started.sessionId() + "/questions/"
                        + originalId + "/attempts", Map.of("answer", "FIRST-ANSWER"), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        String attempts = runUrl + "/questions/" + replaced.pendingQuestion().id() + "/attempts";
        CoachRunView graded = rest.postForObject(attempts, Map.of("answer", "错误答案"), CoachRunView.class);
        assertThat(graded.status()).isEqualTo("WAITING_REVIEW");
        assertThat(graded.pendingAttempt().result()).isEqualTo("incorrect");
        CoachRunView retry = rest.postForObject(attempts, Map.of("answer", "SECOND-ANSWER"), CoachRunView.class);
        assertThat(retry.pendingAttempt()).isEqualTo(graded.pendingAttempt());
        assertThat(retry.masteryCurrent()).isEqualTo(graded.masteryCurrent());

        ask(started.sessionId(), "为什么我这个答案不对？");
        assertThat(LAST_CHAT.get()).contains("错误答案", "SECOND-ANSWER", "incorrect").doesNotContain("\"tools\"");
        CoachRunView latest = rest.getForObject("/api/coach/runs/latest?pathId={pathId}&knowledgePointId={pointId}",
                CoachRunView.class, path.id(), point.id());
        assertThat(latest.id()).isEqualTo(started.id());
        assertThat(latest.status()).isEqualTo("WAITING_REVIEW");
        assertThat(latest.stepCount()).isEqualTo(graded.stepCount());

        CoachRunView completed = rest.postForObject(runUrl + "/advance", Map.of(), CoachRunView.class);
        assertThat(completed.status()).isEqualTo("COMPLETED");
        ask(started.sessionId(), "结束后还能再讲一次吗？");
        assertThat(rest.getForObject("/api/sessions/" + started.sessionId() + "/messages", MessageView[].class))
                .extracting(MessageView::content)
                .contains("请给一题具体的例子", "为什么我这个答案不对？", "结束后还能再讲一次吗？");
    }

    @Test
    void masteredPointCanStillStartAReviewExercise() {
        PathView path = rest.postForObject("/api/paths", Map.of("topic", "复习加法"), PathView.class);
        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "进位"), ModuleView.class);
        KnowledgePointView point = rest.postForObject("/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "进位加法", "type", "procedure"), KnowledgePointView.class);
        var storedPoint = points.findById(point.id()).orElseThrow();
        storedPoint.setMastery(1.0);
        storedPoint.setMastered(true);
        points.save(storedPoint);
        when(planner.decide(anyString())).thenReturn(shortQuestion("九加几等于十？", "1"));

        CoachRunView review = rest.postForObject("/api/coach/runs",
                Map.of("pathId", path.id(), "knowledgePointId", point.id()), CoachRunView.class);
        assertThat(review.status()).isEqualTo("WAITING_ANSWER");
        assertThat(review.pendingQuestion().prompt()).isEqualTo("九加几等于十？");

        String runUrl = "/api/coach/runs/" + review.id();
        rest.postForObject(runUrl + "/questions/" + review.pendingQuestion().id() + "/attempts",
                Map.of("answer", "1"), CoachRunView.class);
        CoachRunView advanced = rest.postForObject(runUrl + "/advance", Map.of(), CoachRunView.class);
        assertThat(advanced.status()).isEqualTo("COMPLETED");
        assertThat(advanced.stopReason()).isEqualTo("已完成本轮复习。");
    }

    private void ask(String sessionId, String message) {
        String response = rest.postForObject("/api/chat/sessions/" + sessionId + "/turns",
                Map.of("message", message), String.class);
        assertThat(response).contains("event:done", "教练回答");
    }

    private static CoachDecision choiceQuestion() {
        return new CoachDecision("CREATE_QUESTION", "检验理解", null, null, null,
                new QuestionDraft("choice", "1 + 1 = ?",
                        List.of(new OptionView("A", "1"), new OptionView("B", "2")), "B", "B 正确"), null);
    }

    private static CoachDecision shortQuestion(String prompt, String answer) {
        return new CoachDecision("CREATE_QUESTION", "练习", null, null, null,
                new QuestionDraft("short", prompt, List.of(), answer, "这里需要做一次进位。"),
                null);
    }

    private static HttpServer startChatModel() {
        try {
            HttpServer provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            provider.createContext("/v1/chat/completions", exchange -> {
                LAST_CHAT.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                var request = JSON.readTree(LAST_CHAT.get());
                var messages = request.path("messages");
                boolean swap = request.has("tools")
                        && REQUEST_REPLACEMENT.equals(messages.get(messages.size() - 1).path("content").asText());
                String body = swap ? """
                        data: {"id":"swap","object":"chat.completion.chunk","created":0,"model":"test","choices":[{"index":0,"delta":{"role":"assistant","tool_calls":[{"index":0,"id":"call1","type":"function","function":{"name":"replaceQuestion","arguments":"{}"}}]},"finish_reason":null}]}

                        data: {"id":"swap","object":"chat.completion.chunk","created":0,"model":"test","choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}

                        data: [DONE]

                        """ : """
                        data: {"id":"coach-chat","object":"chat.completion.chunk","created":0,"model":"test","choices":[{"index":0,"delta":{"role":"assistant","content":"教练回答"},"finish_reason":null}]}

                        data: {"id":"coach-chat","object":"chat.completion.chunk","created":0,"model":"test","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

                        data: [DONE]

                        """;
                byte[] reply = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
                exchange.sendResponseHeaders(200, reply.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(reply);
                }
            });
            provider.start();
            return provider;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}

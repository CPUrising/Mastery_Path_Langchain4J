package com.masterypath.coach;

import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.planning.CoachPlanner;

import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.dto.CoachStepView;
import com.masterypath.learning.dto.AttemptResult;
import com.masterypath.learning.dto.KnowledgePointView;
import com.masterypath.learning.dto.ModuleView;
import com.masterypath.learning.dto.PathView;

import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import dev.langchain4j.store.memory.chat.InMemoryChatMemoryStore;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(CoachApiTest.MemoryConfig.class)
class CoachApiTest {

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
                () -> "http://127.0.0.1:9/v1");
    }

    @Autowired
    TestRestTemplate rest;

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
                new CoachDecision("CREATE_QUESTION", "检验理解", null, null, null,
                        new CoachDecision.CoachQuestionDraft("choice", "1 + 1 = ?",
                                List.of(new CoachDecision.OptionDraft("A", "1"),
                                        new CoachDecision.OptionDraft("B", "2")),
                                "B", "B 正确"), null),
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
                new CoachDecision("CREATE_QUESTION", "检验", null, null, null,
                        new CoachDecision.CoachQuestionDraft("choice", "1 + 1 = ?",
                                List.of(new CoachDecision.OptionDraft("A", "1"),
                                        new CoachDecision.OptionDraft("B", "2")),
                                "B", "B 正确"), null));

        CoachRunView started = rest.postForObject("/api/coach/runs",
                Map.of("pathId", path.id(), "knowledgePointId", point.id()),
                CoachRunView.class);

        assertThat(started.status()).isEqualTo("WAITING_ANSWER");
        assertThat(started.steps()).extracting(CoachStepView::type)
                .contains("MATERIAL", "MISTAKE", "HINT", "QUESTION");
    }
}

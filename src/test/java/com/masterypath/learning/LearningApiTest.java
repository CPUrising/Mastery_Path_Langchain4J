package com.masterypath.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.masterypath.learning.dto.AttemptResult;
import com.masterypath.learning.dto.KnowledgePointView;
import com.masterypath.learning.dto.LearningTargetView;
import com.masterypath.learning.dto.MessageView;
import com.masterypath.learning.dto.ModuleView;
import com.masterypath.learning.dto.PathSummary;
import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.dto.SessionView;
import com.masterypath.learning.entity.Question;
import com.masterypath.learning.service.LearningService;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(LearningApiTest.MemoryConfig.class)
class LearningApiTest {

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
                () -> "jdbc:sqlite:file:learning-api-test?mode=memory&cache=shared");
        registry.add("langchain4j.open-ai.streaming-chat-model.api-key", () -> "test-key");
        registry.add("langchain4j.open-ai.streaming-chat-model.base-url",
                () -> "http://127.0.0.1:9/v1");
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    LearningService learningService;

    @Test
    void createsPathModuleKnowledgePointAndSession() {
        PathView path = rest.postForObject("/api/paths",
                Map.of("topic", "高中数学 · 一次函数", "goal", "能独立解应用题"),
                PathView.class);
        assertThat(path.id()).isNotBlank();
        assertThat(path.modules()).isEmpty();

        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "一次函数的概念"), ModuleView.class);
        assertThat(module.title()).isEqualTo("一次函数的概念");

        KnowledgePointView point = rest.postForObject(
                "/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "斜率的意义", "type", "concept"),
                KnowledgePointView.class);
        assertThat(point.type()).isEqualTo("concept");
        assertThat(point.mastery()).isZero();

        PathView loaded = rest.getForObject("/api/paths/" + path.id(), PathView.class);
        assertThat(loaded.modules()).hasSize(1);
        assertThat(loaded.modules().get(0).knowledgePoints())
                .extracting(KnowledgePointView::title)
                .containsExactly("斜率的意义");

        SessionView session = rest.postForObject("/api/paths/" + path.id() + "/sessions",
                Map.of("mode", "study"), SessionView.class);
        assertThat(session.mode()).isEqualTo("study");
        assertThat(rest.getForObject("/api/sessions/" + session.id() + "/messages",
                MessageView[].class)).isEmpty();
    }

    @Test
    void pathSummaryIncludesDueReviewCount() {
        PathView path = rest.postForObject("/api/paths",
                Map.of("topic", "复习统计测试", "goal", "验证待复习计数"),
                PathView.class);
        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "复习模块"), ModuleView.class);
        KnowledgePointView point = rest.postForObject(
                "/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "到期知识点", "type", "concept"),
                KnowledgePointView.class);

        assertThat(findSummary(path.id()).dueReviewCount()).isZero();

        jdbc.update("update knowledge_point set review_due_at = ? where id = ?",
                "2000-01-01T00:00:00Z", point.id());

        String reviews = "/api/paths/" + path.id() + "/review";
        assertThat(findSummary(path.id()).dueReviewCount()).isZero();
        assertThat(rest.getForObject(reviews, LearningTargetView[].class)).isEmpty();
        assertThat(rest.getForObject("/api/paths/" + path.id(), PathView.class)
                .modules().getFirst().knowledgePoints().getFirst().reviewDueAt()).isNull();
        jdbc.update("update knowledge_point set mastery = 0.8, mastered = 1 where id = ?", point.id());
        assertThat(findSummary(path.id()).dueReviewCount()).isEqualTo(1);
        assertThat(findSummary(path.id()).masteredCount()).isEqualTo(1);
        assertThat(rest.getForObject(reviews, LearningTargetView[].class))
                .extracting(LearningTargetView::knowledgePointId).containsExactly(point.id());
    }

    @Test
    void correctAnswerAdvancesReviewSchedule() {
        PathView path = rest.postForObject("/api/paths",
                Map.of("topic", "复习调度测试", "goal", "验证 SM-2"),
                PathView.class);
        ModuleView module = rest.postForObject("/api/paths/" + path.id() + "/modules",
                Map.of("title", "调度模块"), ModuleView.class);
        KnowledgePointView point = rest.postForObject(
                "/api/modules/" + module.id() + "/knowledge-points",
                Map.of("title", "调度知识点", "type", "concept"),
                KnowledgePointView.class);
        SessionView session = rest.postForObject(
                "/api/paths/" + path.id() + "/sessions",
                Map.of("mode", "study", "knowledge_point_id", point.id()),
                SessionView.class);

        Question question = learningService.createQuestion(session.id(), "choice",
                "1 + 1 = ?",
                "[{\"label\":\"A\",\"body\":\"1\"},{\"label\":\"B\",\"body\":\"2\"}]",
                "B", "B 正确");

        AttemptResult result = rest.postForObject(
                "/api/sessions/" + session.id() + "/questions/" + question.getId()
                        + "/attempts",
                Map.of("answer", "B"), AttemptResult.class);
        assertThat(result.result()).isEqualTo("correct");
        assertThat(jdbc.queryForObject("select review_due_at from knowledge_point where id = ?",
                String.class, point.id())).isNull();
        for (int i = 0; i < 3; i++) {
            Question practice = learningService.createQuestion(session.id(), "short", "1 + 1 = ?", "", "2", "");
            learningService.submitAnswer(session.id(), practice.getId(), "2");
        }

        Map<String, Object> row = jdbc.queryForMap(
                "select ease_factor, interval_days, repetitions, review_due_at "
                        + "from knowledge_point where id = ?", point.id());
        assertThat(((Number) row.get("interval_days")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("repetitions")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("ease_factor")).doubleValue())
                .isCloseTo(2.6, within(1e-9));
        assertThat(row.get("review_due_at")).isNotNull();
        Question review = learningService.createQuestion(session.id(), "short", "2 + 2 = ?", "", "4", "");
        learningService.submitAnswer(session.id(), review.getId(), "5");
        assertThat(jdbc.queryForObject("select review_due_at from knowledge_point where id = ?",
                String.class, point.id())).isNull();
    }

    private PathSummary findSummary(String pathId) {
        PathSummary[] paths = rest.getForObject("/api/paths", PathSummary[].class);
        return Arrays.stream(paths)
                .filter(path -> path.id().equals(pathId))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void flywayCreatesTheCoreTables() {
        List<String> tables = jdbc.queryForList(
                "select name from sqlite_master where type = 'table'", String.class);
        assertThat(tables).contains(
                "learning_path", "module", "knowledge_point", "learning_session",
                "chat_message", "question", "question_attempt");
    }
}

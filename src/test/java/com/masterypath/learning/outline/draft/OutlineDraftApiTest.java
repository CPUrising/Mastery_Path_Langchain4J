package com.masterypath.learning.outline.draft;

import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.outline.OutlinePlan;
import com.masterypath.learning.outline.draft.domain.ClarifyQuestion;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;
import com.masterypath.learning.outline.draft.dto.OutlineDraftStepView;
import com.masterypath.learning.outline.draft.dto.OutlineDraftView;
import com.masterypath.learning.outline.draft.planning.OutlineDraftPlanner;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OutlineDraftApiTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:file:outline-draft-test?mode=memory&cache=shared");
        registry.add("langchain4j.open-ai.streaming-chat-model.api-key", () -> "test-key");
        registry.add("langchain4j.open-ai.streaming-chat-model.base-url",
                () -> "http://127.0.0.1:9/v1");
    }

    @Autowired
    TestRestTemplate rest;

    @MockitoBean
    OutlineDraftPlanner planner;

    @Test
    void clarifiesGeneratesRevisesAndConfirmsDraft() {
        PathView path = rest.postForObject("/api/paths",
                Map.of("topic", "二次函数", "goal", "掌握顶点式"), PathView.class);

        OutlinePlan draftPlan = new OutlinePlan(List.of(
                new OutlinePlan.ModuleDraft("基础", List.of(
                        new OutlinePlan.KnowledgePointDraft("顶点式", "concept")))));
        OutlinePlan revisedPlan = new OutlinePlan(List.of(
                new OutlinePlan.ModuleDraft("基础", List.of(
                        new OutlinePlan.KnowledgePointDraft("顶点式", "concept"),
                        new OutlinePlan.KnowledgePointDraft("对称轴", "procedure")))));

        when(planner.decide(anyString())).thenReturn(
                new OutlineDraftDecision("ASK_CLARIFY", "先了解基础",
                        List.of(new ClarifyQuestion("level", "你目前的基础？",
                                List.of("零基础", "学过"))), null),
                new OutlineDraftDecision("GENERATE_DRAFT", "生成草稿", null, draftPlan),
                new OutlineDraftDecision("REVISE_DRAFT", "按意见修改", null, revisedPlan));

        OutlineDraftView started = rest.postForObject(
                "/api/paths/" + path.id() + "/outline/draft", null, OutlineDraftView.class);
        assertThat(started.status()).isEqualTo("WAITING_ANSWER");
        assertThat(started.pendingQuestions()).hasSize(1);

        OutlineDraftView answered = rest.postForObject(
                "/api/outline-drafts/" + started.id() + "/answers",
                Map.of("answers", Map.of("level", "零基础")), OutlineDraftView.class);
        assertThat(answered.status()).isEqualTo("WAITING_REVIEW");
        assertThat(answered.plan()).isNotNull();
        assertThat(answered.steps()).extracting(OutlineDraftStepView::type)
                .contains("CLARIFY", "ANSWER", "DRAFT");

        OutlineDraftView revised = rest.postForObject(
                "/api/outline-drafts/" + started.id() + "/revise",
                Map.of("message", "加一个对称轴"), OutlineDraftView.class);
        assertThat(revised.status()).isEqualTo("WAITING_REVIEW");
        assertThat(revised.plan().modules().get(0).knowledgePoints()).hasSize(2);
        assertThat(revised.steps()).extracting(OutlineDraftStepView::type)
                .contains("REVISION_REQUEST", "REVISE");

        PathView confirmed = rest.postForObject(
                "/api/outline-drafts/" + started.id() + "/confirm", null, PathView.class);
        assertThat(confirmed.modules()).hasSize(1);
        assertThat(confirmed.modules().get(0).knowledgePoints()).hasSize(2);

        PathView loaded = rest.getForObject("/api/paths/" + path.id(), PathView.class);
        assertThat(loaded.modules()).hasSize(1);
        assertThat(loaded.modules().get(0).knowledgePoints()).hasSize(2);
    }
}

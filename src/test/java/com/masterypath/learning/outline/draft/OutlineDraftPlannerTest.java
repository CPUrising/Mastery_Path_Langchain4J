package com.masterypath.learning.outline.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.learning.outline.OutlinePlanParser;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;
import com.masterypath.learning.outline.draft.planning.OutlineDraftPlanner;

import dev.langchain4j.model.chat.ChatModel;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OutlineDraftPlannerTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final OutlineDraftPlanner planner = new OutlineDraftPlanner(
            chatModel, objectMapper, new OutlinePlanParser(objectMapper));

    @Test
    void parsesClarifyDecision() {
        when(chatModel.chat(anyString())).thenReturn("""
                {"action":"ASK_CLARIFY","reason":"先了解基础",
                 "questions":[{"field":"level","prompt":"你目前的基础？","options":["零基础","学过"]}]}
                """);

        OutlineDraftDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("ASK_CLARIFY");
        assertThat(decision.questions()).hasSize(1);
        assertThat(decision.questions().get(0).field()).isEqualTo("level");
    }

    @Test
    void parsesGenerateDraftDecision() {
        when(chatModel.chat(anyString())).thenReturn("""
                {"action":"GENERATE_DRAFT","reason":"生成草稿","plan":{"modules":[
                  {"title":"基础","knowledgePoints":[{"title":"顶点式","type":"concept"}]}
                ]}}
                """);

        OutlineDraftDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("GENERATE_DRAFT");
        assertThat(decision.plan().modules()).hasSize(1);
        assertThat(decision.plan().modules().get(0).knowledgePoints()).hasSize(1);
    }

    @Test
    void parsesReviseDecision() {
        when(chatModel.chat(anyString())).thenReturn("""
                {"action":"REVISE_DRAFT","reason":"按意见修改","plan":{"modules":[
                  {"title":"基础","knowledgePoints":[
                    {"title":"顶点式","type":"concept"},
                    {"title":"对称轴","type":"procedure"}
                  ]}
                ]}}
                """);

        OutlineDraftDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("REVISE_DRAFT");
        assertThat(decision.plan().modules().get(0).knowledgePoints()).hasSize(2);
    }

    @Test
    void rejectsClarifyWithoutQuestions() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"ASK_CLARIFY\",\"reason\":\"先了解\"}");

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("questions");
    }

    @Test
    void rejectsInvalidPlan() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"GENERATE_DRAFT\",\"plan\":{\"modules\":[]}}");

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

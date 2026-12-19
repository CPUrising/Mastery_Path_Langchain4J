package com.masterypath.coach;

import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.planning.CoachPlanner;

import com.fasterxml.jackson.databind.ObjectMapper;

import dev.langchain4j.model.chat.ChatModel;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CoachPlannerTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final CoachPlanner planner = new CoachPlanner(chatModel, new ObjectMapper());

    @Test
    void parsesExplainDecisionWithFences() {
        when(chatModel.chat(anyString())).thenReturn("""
                ```json
                {"action":"explain","reason":"先讲概念","explanation":"斜率表示变化率。"}
                ```
                """);

        CoachDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("EXPLAIN");
        assertThat(decision.explanation()).contains("变化率");
    }

    @Test
    void parsesQuestionDecision() {
        when(chatModel.chat(anyString())).thenReturn("""
                {"action":"CREATE_QUESTION","reason":"检验理解","question":{
                "type":"choice","prompt":"y=2x 的斜率是？",
                "options":[{"label":"A","body":"1"},{"label":"B","body":"2"}],
                "expectedAnswer":"B","explanation":"系数就是斜率"}}
                """);

        CoachDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("CREATE_QUESTION");
        assertThat(decision.question().type()).isEqualTo("choice");
        assertThat(decision.question().options()).hasSize(2);
        assertThat(decision.question().expectedAnswer()).isEqualTo("B");
    }

    @Test
    void parsesFinishDecision() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"FINISH\",\"reason\":\"done\",\"summary\":\"已掌握\"}");

        CoachDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("FINISH");
        assertThat(decision.summary()).isEqualTo("已掌握");
    }

    @Test
    void rejectsInvalidJson() {
        when(chatModel.chat(anyString())).thenReturn("not json");

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsChoiceWithoutEnoughOptions() {
        when(chatModel.chat(anyString())).thenReturn("""
                {"action":"CREATE_QUESTION","question":{"type":"choice","prompt":"?",
                "options":[{"label":"A","body":"1"}],"expectedAnswer":"A"}}
                """);

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("至少需要 2 个选项");
    }

    @Test
    void planningAndReplacementRejectAmbiguousChoiceLabels() {
        when(chatModel.chat(anyString())).thenReturn("""
                {"action":"CREATE_QUESTION","question":{"type":"choice","prompt":"?","expectedAnswer":"A",
                "options":[{"label":"A","body":"1"},{"label":" a ","body":"2"}]}}
                """);

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("选项标签不能重复");
        assertThatThrownBy(() -> planner.replaceQuestion("context", "换一道题"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("选项标签不能重复");
    }

    @Test
    void parsesSearchDecision() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"SEARCH\",\"reason\":\"查资料\",\"query\":\"二次函数 顶点式\"}");

        CoachDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("SEARCH");
        assertThat(decision.query()).isEqualTo("二次函数 顶点式");
    }

    @Test
    void parsesReviewMistakesDecision() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"REVIEW_MISTAKES\",\"reason\":\"看错题\"}");

        CoachDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("REVIEW_MISTAKES");
    }

    @Test
    void parsesHintDecision() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"HINT\",\"reason\":\"给提示\",\"hint\":\"先看成立条件\"}");

        CoachDecision decision = planner.decide("context");

        assertThat(decision.action()).isEqualTo("HINT");
        assertThat(decision.hint()).isEqualTo("先看成立条件");
    }

    @Test
    void rejectsSearchWithoutQuery() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"SEARCH\",\"reason\":\"查资料\"}");

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("query");
    }

    @Test
    void rejectsHintWithoutHint() {
        when(chatModel.chat(anyString())).thenReturn(
                "{\"action\":\"HINT\",\"reason\":\"给提示\"}");

        assertThatThrownBy(() -> planner.decide("context"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("hint");
    }
}

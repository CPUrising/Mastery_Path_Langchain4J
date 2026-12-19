package com.masterypath.learning.outline.draft.planning;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.learning.outline.OutlinePlan;
import com.masterypath.learning.outline.OutlinePlanParser;
import com.masterypath.learning.outline.draft.domain.ClarifyQuestion;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;

import dev.langchain4j.model.chat.ChatModel;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 大纲草稿规划器：澄清需求 / 生成草稿 / 按用户意见修改草稿。 */
@Component
public class OutlineDraftPlanner {

    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;
    private final OutlinePlanParser planParser;

    public OutlineDraftPlanner(@Qualifier("outlineChatModel") ChatModel chatModel,
                               ObjectMapper objectMapper,
                               OutlinePlanParser planParser) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
        this.planParser = planParser;
    }

    public OutlineDraftDecision decide(String context) {
        String prompt = """
                你是 MasteryPath 的课程大纲规划助手，正在和学习者一起制定学习大纲。
                每一步只能选择一个动作，只输出一个 JSON 对象，不要 Markdown 代码块，不要解释。

                可选动作：
                1. 澄清需求：
                {"action":"ASK_CLARIFY","reason":"为什么需要先问","questions":[{"field":"level","prompt":"你目前的掌握程度？","options":["零基础","学过但不熟","基本掌握"]}]}
                2. 生成草稿：
                {"action":"GENERATE_DRAFT","reason":"为什么这样设计","plan":{"modules":[{"title":"模块名","knowledgePoints":[{"title":"知识点","type":"concept"}]}]}}
                3. 修改草稿：
                {"action":"REVISE_DRAFT","reason":"为什么这样改","plan":{"modules":[{"title":"模块名","knowledgePoints":[{"title":"知识点","type":"concept"}]}]}}

                规则：
                - 还没有澄清答案且没有草稿时，先 ASK_CLARIFY，问 2-4 个问题（基础水平、每周时间、学习偏好等），每个问题给 3-4 个选项。
                - 已经有澄清答案且没有草稿时，输出 GENERATE_DRAFT。
                - 已有草稿且用户提出修改要求时，输出 REVISE_DRAFT，返回完整的新草稿，保留未修改的部分。
                - 草稿要求：3-6 个模块，每个模块 2-5 个知识点；type 只能是 memory / procedure / concept / design；知识点要具体、可检验。
                - 只输出 JSON。

                当前上下文：
                %s
                """.formatted(context);
        String raw;
        try {
            raw = chatModel.chat(prompt);
        } catch (RuntimeException e) {
            throw new IllegalStateException("大纲规划模型调用失败: " + e.getMessage(), e);
        }
        String json = extractJson(raw);
        OutlineDraftDecision decision;
        try {
            decision = objectMapper.readValue(json, OutlineDraftDecision.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("大纲规划决策不是合法 JSON: " + truncate(raw, 400), e);
        }
        return normalize(decision);
    }

    private OutlineDraftDecision normalize(OutlineDraftDecision decision) {
        if (decision == null) {
            throw new IllegalArgumentException("大纲规划决策为空");
        }
        String action = trim(decision.action()).toUpperCase(Locale.ROOT);
        switch (action) {
            case "ASK_CLARIFY" -> {
                List<ClarifyQuestion> questions = normalizeQuestions(decision.questions());
                if (questions.isEmpty()) {
                    throw new IllegalArgumentException("ASK_CLARIFY 缺少 questions");
                }
                return new OutlineDraftDecision(action, trim(decision.reason()), questions, null);
            }
            case "GENERATE_DRAFT", "REVISE_DRAFT" -> {
                if (decision.plan() == null) {
                    throw new IllegalArgumentException(action + " 缺少 plan");
                }
                OutlinePlan validated = validatePlan(decision.plan());
                return new OutlineDraftDecision(action, trim(decision.reason()), List.of(), validated);
            }
            default -> throw new IllegalArgumentException("未知的大纲动作: " + decision.action());
        }
    }

    private OutlinePlan validatePlan(OutlinePlan plan) {
        try {
            return planParser.parse(objectMapper.writeValueAsString(plan));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("大纲草稿不是合法 JSON", e);
        }
    }

    private static List<ClarifyQuestion> normalizeQuestions(List<ClarifyQuestion> questions) {
        List<ClarifyQuestion> result = new ArrayList<>();
        if (questions == null) {
            return result;
        }
        for (ClarifyQuestion question : questions) {
            if (question == null) {
                continue;
            }
            String field = trim(question.field());
            String prompt = trim(question.prompt());
            if (field.isBlank() || prompt.isBlank()) {
                continue;
            }
            List<String> options = new ArrayList<>();
            if (question.options() != null) {
                for (String option : question.options()) {
                    if (option != null && !option.isBlank()) {
                        options.add(option.strip());
                    }
                }
            }
            result.add(new ClarifyQuestion(field, prompt, options));
        }
        return result;
    }

    private static String extractJson(String raw) {
        String text = trim(raw);
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline >= 0) {
                text = text.substring(firstNewline + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
            text = text.strip();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("大纲规划没有返回 JSON: " + truncate(raw, 400));
        }
        return text.substring(start, end + 1);
    }

    private static String trim(String value) {
        return value == null ? "" : value.strip();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.strip();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}

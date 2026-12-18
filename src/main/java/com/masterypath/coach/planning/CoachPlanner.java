package com.masterypath.coach.planning;

import com.fasterxml.jackson.databind.ObjectMapper;

import dev.langchain4j.model.chat.ChatModel;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 教练决策器：每一步只让模型在 EXPLAIN / CREATE_QUESTION / FINISH 中选一个。
 *
 * <p>模型只负责决策，真正的执行、暂停和恢复由 {@link CoachService} 完成。
 */
@Component
public class CoachPlanner {

    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    public CoachPlanner(@Qualifier("outlineChatModel") ChatModel chatModel,
                        ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    public CoachDecision decide(String context) {
        String prompt = """
                你是 MasteryPath 的学习教练，目标是把当前知识点练到掌握度 >= 0.8。
                每一步只能选择一个动作，只输出一个 JSON 对象，不要 Markdown 代码块，不要解释。

                可选动作：
                1. 讲解：
                {"action":"EXPLAIN","reason":"为什么这一步要讲解","explanation":"给学习者的讲解内容"}
                2. 出题：
                {"action":"CREATE_QUESTION","reason":"为什么出这道题","question":{"type":"choice","prompt":"题干","options":[{"label":"A","body":"选项内容"},{"label":"B","body":"选项内容"}],"expectedAnswer":"B","explanation":"解析"}}
                简答题把 type 设为 "short"，options 设为 []，expectedAnswer 写标准答案。
                3. 检索资料：
                {"action":"SEARCH","reason":"为什么需要查资料","query":"具体检索关键词"}
                4. 回顾错题：
                {"action":"REVIEW_MISTAKES","reason":"为什么需要回顾错题"}
                5. 给提示：
                {"action":"HINT","reason":"为什么给提示","hint":"不能直接泄露答案的提示"}
                6. 结束：
                {"action":"FINISH","reason":"为什么结束","summary":"给学习者的总结"}

                规则：
                - 先判断当前掌握度、最近作答和已有步骤，再决定下一步。
                - 需要依据关联资料库的精确内容时，先 SEARCH，再讲解或出题；不要空泛地反复检索。
                - 已经讲解过同一个点，优先出题检验；不要连续重复同一道题。
                - 连续 2 次未答对时，优先 REVIEW_MISTAKES 或 HINT，再换一种讲法或降低难度。
                - HINT 只给方向，不能直接说出答案。
                - 选择题必须有 2-4 个选项，expectedAnswer 必须是其中一个 label。
                - 只出 choice 或 short，不要出 open。
                - 题目和讲解不要直接泄露标准答案；解析放在 explanation。
                - 掌握度达到目标时输出 FINISH。
                - 最多 12 步，当前步数见上下文。

                当前上下文：
                %s
                """.formatted(context);
        String raw;
        try {
            raw = chatModel.chat(prompt);
        } catch (RuntimeException e) {
            throw new IllegalStateException("教练模型调用失败: " + e.getMessage(), e);
        }
        String json = extractJson(raw);
        CoachDecision decision;
        try {
            decision = objectMapper.readValue(json, CoachDecision.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("教练决策不是合法 JSON: " + truncate(raw, 400), e);
        }
        return normalize(decision);
    }

    private static CoachDecision normalize(CoachDecision decision) {
        if (decision == null) {
            throw new IllegalArgumentException("教练决策为空");
        }
        String action = trim(decision.action()).toUpperCase(Locale.ROOT);
        switch (action) {
            case "EXPLAIN" -> {
                if (trim(decision.explanation()).isBlank()) {
                    throw new IllegalArgumentException("EXPLAIN 缺少 explanation");
                }
            }
            case "CREATE_QUESTION" -> validateQuestion(decision.question());
            case "SEARCH" -> {
                if (trim(decision.query()).isBlank()) {
                    throw new IllegalArgumentException("SEARCH 缺少 query");
                }
            }
            case "HINT" -> {
                if (trim(decision.hint()).isBlank()) {
                    throw new IllegalArgumentException("HINT 缺少 hint");
                }
            }
            case "REVIEW_MISTAKES", "FINISH" -> {
                // 这两个动作不需要额外参数
            }
            default -> throw new IllegalArgumentException("未知的教练动作: " + decision.action());
        }
        return new CoachDecision(action, trim(decision.reason()), trim(decision.explanation()),
                trim(decision.query()), trim(decision.hint()),
                normalizeQuestion(decision.question()), trim(decision.summary()));
    }

    private static void validateQuestion(CoachDecision.CoachQuestionDraft question) {
        if (question == null) {
            throw new IllegalArgumentException("CREATE_QUESTION 缺少 question");
        }
        String type = trim(question.type()).toLowerCase(Locale.ROOT);
        if (!type.equals("choice") && !type.equals("short")) {
            throw new IllegalArgumentException("不支持的题型: " + question.type());
        }
        if (trim(question.prompt()).isBlank()) {
            throw new IllegalArgumentException("题目缺少 prompt");
        }
        if (trim(question.expectedAnswer()).isBlank()) {
            throw new IllegalArgumentException("题目缺少 expectedAnswer");
        }
        if (type.equals("choice")) {
            long count = question.options() == null ? 0 : question.options().stream()
                    .filter(option -> option != null
                            && !trim(option.label()).isBlank()
                            && !trim(option.body()).isBlank())
                    .count();
            if (count < 2) {
                throw new IllegalArgumentException("选择题至少需要 2 个选项");
            }
        }
    }

    private static CoachDecision.CoachQuestionDraft normalizeQuestion(
            CoachDecision.CoachQuestionDraft question) {
        if (question == null) {
            return null;
        }
        List<CoachDecision.OptionDraft> options = new ArrayList<>();
        if (question.options() != null) {
            for (CoachDecision.OptionDraft option : question.options()) {
                if (option == null) {
                    continue;
                }
                String label = trim(option.label());
                String body = trim(option.body());
                if (!label.isBlank() && !body.isBlank()) {
                    options.add(new CoachDecision.OptionDraft(label, body));
                }
            }
        }
        return new CoachDecision.CoachQuestionDraft(
                trim(question.type()).toLowerCase(Locale.ROOT),
                trim(question.prompt()),
                options,
                trim(question.expectedAnswer()),
                trim(question.explanation()));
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
            throw new IllegalArgumentException("教练没有返回 JSON: " + truncate(raw, 400));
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

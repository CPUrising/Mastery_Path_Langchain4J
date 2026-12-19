package com.masterypath.coach.planning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.langchain4j.model.chat.ChatModel;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Locale;

import static com.masterypath.coach.CoachText.truncate;

/**
 * 自主规划和指定换题共享题目格式、决策解析和校验。
 */
@Component
public class CoachPlanner {

    private static final String QUESTION_FORMAT = """
            {"action":"CREATE_QUESTION","reason":"出题原因","question":{"type":"choice","prompt":"题干","options":[{"label":"A","body":"选项内容"},{"label":"B","body":"选项内容"}],"expectedAnswer":"B","explanation":"解析"}}
            只出 choice 或 short。选择题给出 2-4 个互异选项，expectedAnswer 填正确选项的标签。
            简答题 options 设为 []，expectedAnswer 写简短、明确的标准答案。解析写在 explanation，题干不要泄露答案。
            """;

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
                %s
                3. 检索资料：
                {"action":"SEARCH","reason":"为什么需要查资料","query":"具体检索关键词"}
                4. 回顾错题：
                {"action":"REVIEW_MISTAKES","reason":"为什么需要回顾错题"}
                5. 给提示：
                {"action":"HINT","reason":"为什么给提示","hint":"不能直接泄露答案的提示"}
                6. 结束：
                {"action":"FINISH","reason":"为什么结束","summary":"给学习者的总结"}

                规则：
                - 先判断当前掌握度、最近作答和已有步骤，再决定下一步。根据学习者最近的提问和反馈调整讲解或题目。
                - 需要依据关联资料库的精确内容时，先 SEARCH，再讲解或出题；不要空泛地反复检索。
                - 已经讲解过同一个点，优先出题检验；不要连续重复同一道题。
                - 连续 2 次未答对时，优先 REVIEW_MISTAKES 或 HINT，再换一种讲法或降低难度。
                - HINT 只给方向，不能直接说出答案。
                - 讲解时不要直接泄露标准答案。
                - 学习模式下，掌握度达到目标时可以结束。复习模式下，即使已有较高掌握度也需要通过作答验证。
                - 复习模式下，先出题验证或针对错误换一种讲法，上一题还未答对时不要仅因掌握度高而结束。
                - 最多 12 步，当前步数见上下文。

                当前上下文：
                %s
                """.formatted(QUESTION_FORMAT, context);
        return readDecision(prompt);
    }

    public CoachDecision replaceQuestion(String context, String feedback) {
        String prompt = """
                你是 MasteryPath 的学习教练。当前题目被学习者要求更换，请根据意见出一道新题。
                保持同一个知识点。换一种题干或考查角度，确保问题明确且有可判定的答案。
                只输出一个 JSON 对象，格式如下
                %s
                当前学习上下文和原题：
                %s

                换题意见：
                %s
                """.formatted(QUESTION_FORMAT, context, feedback.isBlank() ? "换一道清楚、不同的题。" : feedback);
        CoachDecision decision = readDecision(prompt);
        if (!"CREATE_QUESTION".equals(decision.action())) {
            throw new IllegalArgumentException("换题必须返回 CREATE_QUESTION");
        }
        return decision;
    }

    private CoachDecision readDecision(String prompt) {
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
        } catch (JsonProcessingException e) {
            if (e.getCause() instanceof IllegalArgumentException invalid) throw invalid;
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
            case "CREATE_QUESTION" -> {
                if (decision.question() == null) throw new IllegalArgumentException("CREATE_QUESTION 缺少 question");
                if ("open".equals(decision.question().type())) {
                    throw new IllegalArgumentException("教练练习仅支持选择题和简答题");
                }
            }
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
                decision.question(), trim(decision.summary()));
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
}

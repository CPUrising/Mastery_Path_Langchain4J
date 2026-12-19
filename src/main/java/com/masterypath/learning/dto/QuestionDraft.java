package com.masterypath.learning.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 待保存的题目。教练决策和旧版导师工具共用同一份校验规则。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record QuestionDraft(String type, String prompt, List<OptionView> options,
                            String expectedAnswer, String explanation) {
    public QuestionDraft {
        type = trim(type).toLowerCase(Locale.ROOT);
        prompt = trim(prompt);
        expectedAnswer = trim(expectedAnswer);
        explanation = trim(explanation);
        if (prompt.isEmpty()) throw new IllegalArgumentException("题目缺少 prompt");
        if (expectedAnswer.isEmpty()) throw new IllegalArgumentException("题目缺少 expectedAnswer");
        options = switch (type) {
            case "choice" -> choiceOptions(options, expectedAnswer);
            case "short", "open" -> List.of();
            default -> throw new IllegalArgumentException("不支持的题型: " + type);
        };
    }

    private static List<OptionView> choiceOptions(List<OptionView> options, String answer) {
        if (options == null) throw new IllegalArgumentException("选择题缺少选项");
        List<OptionView> valid = options.stream()
                .filter(Objects::nonNull)
                .map(option -> new OptionView(trim(option.label()), trim(option.body())))
                .filter(option -> !option.label().isEmpty() && !option.body().isEmpty())
                .toList();
        if (valid.size() < 2) throw new IllegalArgumentException("选择题至少需要 2 个选项");
        long labels = valid.stream().map(option -> option.label().toUpperCase(Locale.ROOT)).distinct().count();
        if (labels != valid.size()) throw new IllegalArgumentException("选项标签不能重复");
        if (valid.stream().noneMatch(option -> option.label().equalsIgnoreCase(answer))) {
            throw new IllegalArgumentException("标准答案必须对应一个选项标签");
        }
        return valid;
    }

    private static String trim(String value) {
        return value == null ? "" : value.strip();
    }
}

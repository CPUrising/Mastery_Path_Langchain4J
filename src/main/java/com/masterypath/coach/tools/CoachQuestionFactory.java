package com.masterypath.coach.tools;
import com.masterypath.coach.CoachText;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.learning.entity.Question;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.learning.service.LearningService;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 把模型给出的题目草稿落库。
 *
 * <p>选择题的 options 需要序列化成 question.options_json；
 * 真正的题型/选项/答案校验在 {@link LearningService#createQuestion} 里完成。
 */
@Component
@RequiredArgsConstructor
public class CoachQuestionFactory {

    private final LearningService learningService;
    private final ObjectMapper objectMapper;

    public Question create(CoachRun run, CoachDecision.CoachQuestionDraft draft) {
        if (draft == null) {
            throw new IllegalArgumentException("缺少题目");
        }

        // 简答题没有选项，传空串
        String optionsJson = "";
        if (draft.options() != null && !draft.options().isEmpty()) {
            try {
                optionsJson = objectMapper.writeValueAsString(draft.options());
            } catch (Exception e) {
                throw new IllegalArgumentException("选项序列化失败", e);
            }
        }

        // 交给现有学习服务做校验和保存
        return learningService.createQuestion(run.getSessionId(), draft.type(),
                draft.prompt(), optionsJson, draft.expectedAnswer(), draft.explanation());
    }
}

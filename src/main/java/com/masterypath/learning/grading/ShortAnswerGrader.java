package com.masterypath.learning.grading;

import com.masterypath.learning.entity.Question;
import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ShortAnswerGrader implements Grader {
    private final ModelAnswerGrader modelGrader;

    @Override
    public String type() {
        return "short";
    }

    @Override
    public GradingDecision grade(Question question, String answer) {
        if (answer == null || answer.isBlank()) return GradingDecision.ungraded("请先填写答案。");
        // 保留大小写和内部空白，避免把代码、命令和单位中的差异误判为等价。
        if (question.getExpectedAnswer().strip().equals(answer.strip())) {
            return new GradingDecision("correct", "exact match");
        }
        return modelGrader.grade(question, answer);
    }
}

package com.masterypath.learning.grading;

import com.masterypath.learning.entity.Question;
import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OpenGrader implements Grader {
    private final ModelAnswerGrader modelGrader;

    @Override
    public String type() {
        return "open";
    }

    @Override
    public GradingDecision grade(Question question, String answer) {
        return modelGrader.grade(question, answer);
    }
}

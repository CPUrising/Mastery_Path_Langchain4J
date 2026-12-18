package com.masterypath.coach.tools;
import com.masterypath.coach.CoachText;

import com.masterypath.coach.domain.CoachRun;
import com.masterypath.learning.entity.Question;
import com.masterypath.learning.entity.QuestionAttempt;
import com.masterypath.learning.repository.QuestionAttemptRepository;
import com.masterypath.learning.repository.QuestionRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 从当前教练 session 里挑出最近的错题，供模型针对性讲解或出相似题。
 */
@Component
@RequiredArgsConstructor
public class CoachMistakeReader {

    private static final int MAX_MISTAKES = 3;

    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository attemptRepository;

    public String review(CoachRun run) {
        List<Question> questions = questionRepository
                .findBySessionIdOrderByCreatedAtAsc(run.getSessionId());

        StringBuilder sb = new StringBuilder();
        int found = 0;

        // 从最新的题往前找，最多取 MAX_MISTAKES 道非 correct 的题
        for (int i = questions.size() - 1; i >= 0 && found < MAX_MISTAKES; i--) {
            Question question = questions.get(i);
            QuestionAttempt attempt = attemptRepository
                    .findFirstByQuestionIdOrderByIdDesc(question.getId()).orElse(null);
            if (attempt == null || "correct".equals(attempt.getResult())) {
                continue;
            }
            found++;
            sb.append("- 题目：").append(CoachText.truncate(question.getPrompt(), 160))
                    .append("；你的答案：").append(CoachText.truncate(attempt.getAnswer(), 80))
                    .append("；结果：").append(attempt.getResult());
            if (question.getExplanation() != null && !question.getExplanation().isBlank()) {
                sb.append("；解析：")
                        .append(CoachText.truncate(question.getExplanation(), 200));
            }
            sb.append("\n");
        }

        if (found == 0) {
            return "最近没有答错的题目。";
        }
        return "最近错题：\n" + sb;
    }
}

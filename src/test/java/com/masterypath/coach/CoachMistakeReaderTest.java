package com.masterypath.coach;

import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.tools.CoachMistakeReader;

import com.masterypath.learning.entity.Question;
import com.masterypath.learning.entity.QuestionAttempt;
import com.masterypath.learning.repository.QuestionAttemptRepository;
import com.masterypath.learning.repository.QuestionRepository;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CoachMistakeReaderTest {

    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final QuestionAttemptRepository attemptRepository =
            mock(QuestionAttemptRepository.class);
    private final CoachMistakeReader reader =
            new CoachMistakeReader(questionRepository, attemptRepository);

    @Test
    void reviewsOnlyNonCorrectAttemptsNewestFirst() {
        Question correct = Question.create("p", "s", "k", "choice",
                "correct question", "[]", "A", "ok");
        Question wrong = Question.create("p", "s", "k", "choice",
                "wrong question", "[]", "B", "because");

        when(questionRepository.findBySessionIdOrderByCreatedAtAsc("s"))
                .thenReturn(List.of(correct, wrong));
        when(attemptRepository.findFirstByQuestionIdOrderByIdDesc(correct.getId()))
                .thenReturn(Optional.of(QuestionAttempt.of(correct.getId(), "A", "correct")));
        when(attemptRepository.findFirstByQuestionIdOrderByIdDesc(wrong.getId()))
                .thenReturn(Optional.of(QuestionAttempt.of(wrong.getId(), "C", "incorrect")));

        CoachRun run = CoachRun.create("p", "k", "s", "goal", 0, 0.8, 12);

        String review = reader.review(run);

        assertThat(review)
                .contains("wrong question")
                .contains("你的答案：C")
                .contains("incorrect")
                .contains("because")
                .doesNotContain("correct question");
    }

    @Test
    void returnsEmptyMessageWhenNoMistakes() {
        when(questionRepository.findBySessionIdOrderByCreatedAtAsc("s"))
                .thenReturn(List.of());

        CoachRun run = CoachRun.create("p", "k", "s", "goal", 0, 0.8, 12);

        assertThat(reader.review(run)).contains("没有答错的题目");
    }
}

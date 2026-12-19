package com.masterypath.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "question_attempt")
@Getter
@Setter
@NoArgsConstructor
public class QuestionAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String questionId;

    @Column(nullable = false)
    private String answer;

    @Column(nullable = false)
    private String result;

    @Column(nullable = false)
    private String grader;

    private String feedback;

    @Column(nullable = false)
    private String createdAt;

    public static QuestionAttempt of(String questionId, String answer, String result) {
        return of(questionId, answer, result, "engine", null);
    }

    public static QuestionAttempt of(String questionId, String answer, String result, String grader, String feedback) {
        QuestionAttempt attempt = new QuestionAttempt();
        attempt.questionId = questionId;
        attempt.answer = answer;
        attempt.result = result;
        attempt.grader = grader;
        attempt.feedback = feedback;
        attempt.createdAt = Instant.now().toString();
        return attempt;
    }

    public String explanationFor(Question question) {
        return feedback == null || feedback.isBlank() ? question.getExplanation() : feedback;
    }
}

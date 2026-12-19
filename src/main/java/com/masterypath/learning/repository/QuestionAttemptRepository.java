package com.masterypath.learning.repository;

import com.masterypath.learning.entity.QuestionAttempt;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface QuestionAttemptRepository extends JpaRepository<QuestionAttempt, Long> {

    boolean existsByQuestionId(String questionId);

    Optional<QuestionAttempt> findFirstByQuestionIdOrderByIdDesc(String questionId);

    @Query(value = """
            SELECT attempt.* FROM question_attempt attempt
            JOIN question ON question.id = attempt.question_id
            WHERE question.session_id = :sessionId
            ORDER BY attempt.id DESC LIMIT 1
            """, nativeQuery = true)
    Optional<QuestionAttempt> findLatestInSession(String sessionId);
}

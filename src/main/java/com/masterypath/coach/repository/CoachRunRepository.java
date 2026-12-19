package com.masterypath.coach.repository;

import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.coach.domain.CoachRun;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;

public interface CoachRunRepository extends JpaRepository<CoachRun, String> {

    Optional<CoachRun> findFirstByPathIdAndKnowledgePointIdAndStatusInOrderByCreatedAtDesc(
            String pathId, String knowledgePointId, Collection<CoachStatus> statuses);

    Optional<CoachRun> findFirstByPathIdAndKnowledgePointIdOrderByCreatedAtDescIdDesc(
            String pathId, String knowledgePointId);

    Optional<CoachRun> findFirstBySessionIdOrderByCreatedAtDescIdDesc(String sessionId);
}

package com.masterypath.coach.repository;

import com.masterypath.coach.domain.CoachStep;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CoachStepRepository extends JpaRepository<CoachStep, Long> {

    List<CoachStep> findByRunIdOrderByStepIndexAsc(String runId);
}

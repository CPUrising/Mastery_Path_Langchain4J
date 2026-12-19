package com.masterypath.learning.outline.draft.repository;

import com.masterypath.learning.outline.draft.domain.OutlineDraftStep;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutlineDraftStepRepository extends JpaRepository<OutlineDraftStep, Long> {

    List<OutlineDraftStep> findByRunIdOrderByStepIndexAsc(String runId);
}

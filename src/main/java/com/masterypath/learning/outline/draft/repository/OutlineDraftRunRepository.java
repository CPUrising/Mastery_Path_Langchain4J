package com.masterypath.learning.outline.draft.repository;

import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStatus;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;

public interface OutlineDraftRunRepository extends JpaRepository<OutlineDraftRun, String> {

    Optional<OutlineDraftRun> findFirstByPathIdAndStatusInOrderByCreatedAtDesc(
            String pathId, Collection<OutlineDraftStatus> statuses);

    Optional<OutlineDraftRun> findFirstByPathIdOrderByCreatedAtDesc(String pathId);
}

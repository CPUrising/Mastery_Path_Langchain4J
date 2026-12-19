package com.masterypath.learning.mapping;

import com.masterypath.learning.dto.PathLibraryView;
import com.masterypath.learning.dto.PathSummary;
import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.entity.KnowledgeLibrary;
import com.masterypath.learning.entity.KnowledgePoint;
import com.masterypath.learning.entity.LearningModule;
import com.masterypath.learning.entity.LearningPath;
import com.masterypath.learning.entity.PathLibrary;
import com.masterypath.learning.policy.ReviewScheduler;
import com.masterypath.learning.repository.KnowledgeLibraryRepository;
import com.masterypath.learning.repository.KnowledgePointRepository;
import com.masterypath.learning.repository.LearningModuleRepository;
import com.masterypath.learning.repository.PathLibraryRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 组装路径视图：查模块、知识点与关联资料库，再交给 {@link LearningViewMapper}。
 */
@Component
@RequiredArgsConstructor
public class PathViewAssembler {

    private final LearningModuleRepository modules;
    private final KnowledgePointRepository points;
    private final PathLibraryRepository pathLibraries;
    private final KnowledgeLibraryRepository libraries;
    private final LearningViewMapper viewMapper;

    public PathView assemble(LearningPath path) {
        List<LearningModule> ownModules =
                modules.findByPathIdOrderBySortOrderAsc(path.getId());
        List<KnowledgePoint> ownPoints = ownModules.isEmpty() ? List.of()
                : points.findByModuleIdInOrderByCreatedAtAsc(
                        ownModules.stream().map(LearningModule::getId).toList());
        return viewMapper.toPathView(path, librariesFor(path.getId()),
                ownModules, ownPoints);
    }

    public PathSummary summary(LearningPath path) {
        List<LearningModule> ownModules =
                modules.findByPathIdOrderBySortOrderAsc(path.getId());
        List<KnowledgePoint> ownPoints = ownModules.isEmpty() ? List.of()
                : points.findByModuleIdInOrderByCreatedAtAsc(
                        ownModules.stream().map(LearningModule::getId).toList());
        Instant now = Instant.now();
        int dueReviewCount = (int) ownPoints.stream()
                .filter(point -> ReviewScheduler.isDue(point.getReviewDueAt(), now))
                .count();
        int masteredCount = (int) ownPoints.stream().filter(KnowledgePoint::isMastered).count();
        return viewMapper.toPathSummary(path, ownModules.size(), ownPoints.size(), masteredCount, dueReviewCount);
    }

    private List<PathLibraryView> librariesFor(String pathId) {
        List<String> libraryIds = pathLibraries.findByPathId(pathId).stream()
                .map(PathLibrary::getLibraryId)
                .toList();
        if (libraryIds.isEmpty()) {
            return List.of();
        }
        Map<String, KnowledgeLibrary> byId = libraries.findAllById(libraryIds).stream()
                .collect(Collectors.toMap(KnowledgeLibrary::getId, Function.identity()));
        return libraryIds.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(library -> new PathLibraryView(library.getId(), library.getName()))
                .toList();
    }
}

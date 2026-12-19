package com.masterypath.learning.mapping;

import com.masterypath.learning.dto.AttachmentView;
import com.masterypath.learning.dto.KnowledgePointView;
import com.masterypath.learning.dto.LearningTargetView;
import com.masterypath.learning.dto.MessageView;
import com.masterypath.learning.dto.ModuleView;
import com.masterypath.learning.dto.PathLibraryView;
import com.masterypath.learning.dto.PathSummary;
import com.masterypath.learning.dto.PathView;
import com.masterypath.learning.dto.SessionView;
import com.masterypath.learning.entity.ChatMessage;
import com.masterypath.learning.entity.KnowledgePoint;
import com.masterypath.learning.entity.LearningModule;
import com.masterypath.learning.entity.LearningPath;
import com.masterypath.learning.entity.LearningSession;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 实体 → 前端视图的纯映射。
 *
 * <p>不查数据库、不做业务判断；只负责字段搬运与结构组装。
 */
@Component
public class LearningViewMapper {

    public SessionView toSessionView(LearningSession session) {
        return new SessionView(session.getId(), session.getPathId(), session.getMode(),
                session.getKnowledgePointId(), session.getTitle(), session.getCreatedAt());
    }

    public LearningTargetView toLearningTargetView(LearningModule module, KnowledgePoint point) {
        return new LearningTargetView(point.getId(), point.getTitle(), point.getType(),
                module.getTitle(), point.getMastery(), point.isMastered(), point.getReviewDueAt());
    }

    public KnowledgePointView toKnowledgePointView(KnowledgePoint point) {
        return new KnowledgePointView(point.getId(), point.getTitle(), point.getType(),
                point.getMastery(), point.isMastered(), point.getReviewDueAt());
    }

    public ModuleView toModuleView(LearningModule module, List<KnowledgePoint> points) {
        return new ModuleView(module.getId(), module.getTitle(), module.getSortOrder(),
                points.stream().map(this::toKnowledgePointView).toList());
    }

    public PathView toPathView(LearningPath path, List<PathLibraryView> libraries,
                               List<LearningModule> modules, List<KnowledgePoint> points) {
        Map<String, List<KnowledgePoint>> byModule = points.stream()
                .collect(Collectors.groupingBy(KnowledgePoint::getModuleId));
        List<ModuleView> moduleViews = modules.stream()
                .map(module -> toModuleView(module,
                        byModule.getOrDefault(module.getId(), List.of())))
                .toList();
        return new PathView(path.getId(), path.getTopic(), path.getGoal(),
                path.getCreatedAt(), path.getUpdatedAt(), libraries, moduleViews);
    }

    public PathSummary toPathSummary(LearningPath path, int moduleCount, int pointCount,
                                     int masteredCount, int dueReviewCount) {
        return new PathSummary(path.getId(), path.getTopic(), path.getGoal(),
                path.getCreatedAt(), moduleCount, pointCount, masteredCount, dueReviewCount);
    }

    public MessageView toMessageView(ChatMessage message, List<AttachmentView> attachments) {
        return new MessageView(message.getRole(), message.getContent(), message.getCreatedAt(), attachments);
    }
}

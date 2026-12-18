package com.masterypath.coach.service;

import com.masterypath.learning.entity.KnowledgePoint;
import com.masterypath.learning.entity.LearningModule;
import com.masterypath.learning.entity.LearningPath;
import com.masterypath.learning.repository.KnowledgePointRepository;
import com.masterypath.learning.repository.LearningModuleRepository;
import com.masterypath.learning.repository.LearningPathRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

/** 负责校验路径 / 模块 / 知识点之间的归属关系。 */
@Component
@RequiredArgsConstructor
public class CoachTargetResolver {

    private final LearningPathRepository pathRepository;
    private final LearningModuleRepository moduleRepository;
    private final KnowledgePointRepository knowledgePointRepository;

    /**
     * 校验 pathId 和 knowledgePointId 都存在，且知识点确实属于该路径。
     *
     * @throws ResponseStatusException 路径/模块/知识点不存在或归属不匹配
     */
    public Target resolve(String pathId, String knowledgePointId) {
        LearningPath path = pathRepository.findById(pathId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "path not found: " + pathId));
        KnowledgePoint point = knowledgePointRepository.findById(knowledgePointId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "knowledge point not found: " + knowledgePointId));
        LearningModule module = moduleRepository.findById(point.getModuleId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "module not found: " + point.getModuleId()));
        if (!pathId.equals(module.getPathId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "knowledge point does not belong to path: " + pathId);
        }
        return new Target(path, module, point);
    }

    /** 决策循环里每轮重新读取知识点，拿到最新掌握度。 */
    public Optional<KnowledgePoint> findPoint(String knowledgePointId) {
        return knowledgePointRepository.findById(knowledgePointId);
    }

    public record Target(LearningPath path, LearningModule module, KnowledgePoint point) {
    }
}

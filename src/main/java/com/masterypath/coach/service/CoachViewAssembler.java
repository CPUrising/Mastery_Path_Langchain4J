package com.masterypath.coach.service;
import com.masterypath.coach.dto.CoachRunView;
import com.masterypath.coach.dto.CoachStepView;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.learning.dto.QuestionCard;
import com.masterypath.learning.dto.QuestionHistoryView.AttemptView;
import com.masterypath.learning.entity.KnowledgePoint;
import com.masterypath.learning.entity.Question;
import com.masterypath.learning.mapping.QuestionCardMapper;
import com.masterypath.learning.repository.KnowledgePointRepository;
import com.masterypath.learning.repository.QuestionAttemptRepository;
import com.masterypath.learning.repository.QuestionRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 把 run 实体组装成前端视图。
 *
 * <p>当前掌握度实时读知识点；保留当前题卡与已提交的答案；步骤按 step_index 排序。
 */
@Component
@RequiredArgsConstructor
public class CoachViewAssembler {

    private final KnowledgePointRepository knowledgePointRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository attemptRepository;
    private final QuestionCardMapper questionCardMapper;
    private final CoachRunStore runStore;

    public CoachRunView assemble(CoachRun run) {
        // 掌握度不存快照，始终读 knowledge_point 的最新值
        KnowledgePoint point = knowledgePointRepository
                .findById(run.getKnowledgePointId()).orElse(null);

        Question question = run.getPendingQuestionId() == null ? null
                : questionRepository.findById(run.getPendingQuestionId()).orElse(null);
        QuestionCard pending = question == null ? null : questionCardMapper.toCard(question);
        AttemptView attempt = question == null ? null : attemptRepository
                .findFirstByQuestionIdOrderByIdDesc(question.getId())
                .map(last -> new AttemptView(last.getAnswer(), last.getResult(), last.explanationFor(question)))
                .orElse(null);

        // 时间线按 step_index 升序
        List<CoachStepView> steps = runStore.steps(run.getId()).stream()
                .map(step -> new CoachStepView(step.getId(), step.getStepIndex(),
                        step.getType().name(), step.getTitle(), step.getContent(),
                        step.getTone(), step.getCreatedAt()))
                .toList();
        return new CoachRunView(run.getId(), run.getPathId(), run.getKnowledgePointId(),
                point == null ? "" : point.getTitle(), run.getSessionId(),
                run.getStatus().name(), run.getGoal(), run.getMasteryStart(),
                run.getMasteryTarget(), point == null ? 0.0 : point.getMastery(),
                run.getStepCount(), run.getMaxSteps(), run.getConsecutiveFailures(),
                run.getStopReason(), pending, attempt, steps);
    }
}

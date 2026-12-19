package com.masterypath.coach.planning;
import com.masterypath.coach.CoachText;

import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStep;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.learning.entity.KnowledgePoint;
import com.masterypath.learning.entity.ChatMessage;
import com.masterypath.learning.entity.LearningModule;
import com.masterypath.learning.entity.LearningPath;
import com.masterypath.learning.entity.Question;
import com.masterypath.learning.entity.QuestionAttempt;
import com.masterypath.learning.repository.LearningModuleRepository;
import com.masterypath.learning.repository.ChatMessageRepository;
import com.masterypath.learning.repository.LearningPathRepository;
import com.masterypath.learning.repository.QuestionAttemptRepository;
import com.masterypath.learning.repository.QuestionRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 组装给模型看的运行时上下文。
 *
 * <p>包含：路径目标、模块、知识点类型、当前掌握度、步数、连续失败、
 * 最近 4 次作答、最近 6 条步骤。模型据此决定下一步是讲解、出题还是结束。
 */
@Component
@RequiredArgsConstructor
public class CoachContextBuilder {

    private final LearningPathRepository pathRepository;
    private final LearningModuleRepository moduleRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository attemptRepository;
    private final ChatMessageRepository messages;
    private final CoachRunStore runStore;

    public String build(CoachRun run, KnowledgePoint point) {
        StringBuilder sb = new StringBuilder();

        // 路径 / 模块 / 知识点
        LearningPath path = pathRepository.findById(run.getPathId()).orElse(null);
        LearningModule module = moduleRepository.findById(point.getModuleId()).orElse(null);
        sb.append("学习路径：").append(path == null ? "未知" : path.getTopic())
                .append("；目标：")
                .append(path == null || path.getGoal() == null || path.getGoal().isBlank()
                        ? "未指定" : path.getGoal())
                .append("\n");
        sb.append("当前模块：").append(module == null ? "未知" : module.getTitle()).append("\n");
        sb.append("当前知识点：").append(point.getTitle())
                .append("（类型：").append(point.getType()).append("）\n");

        // 进度与失败次数
        sb.append("当前掌握度：").append(CoachText.pct(point.getMastery()))
                .append("%；目标：").append(CoachText.pct(run.getMasteryTarget())).append("%\n");
        sb.append("本轮模式：").append(run.isReview() ? "复习，需要通过作答验证" : "学习").append("\n");
        sb.append("已用步数：").append(run.getStepCount())
                .append("/").append(run.getMaxSteps()).append("\n");
        sb.append("连续未答对：").append(run.getConsecutiveFailures()).append(" 次\n");

        // 最近作答：让模型知道哪些题做过、答得怎么样
        List<Question> questions = questionRepository
                .findBySessionIdOrderByCreatedAtAsc(run.getSessionId());
        sb.append("最近作答：\n");
        boolean anyAttempt = false;
        for (int i = Math.max(0, questions.size() - 4); i < questions.size(); i++) {
            Question question = questions.get(i);
            QuestionAttempt attempt = attemptRepository
                    .findFirstByQuestionIdOrderByIdDesc(question.getId()).orElse(null);
            if (attempt == null) {
                continue;
            }
            anyAttempt = true;
            sb.append("- 题目：").append(CoachText.truncate(question.getPrompt(), 120))
                    .append("；答案：").append(CoachText.truncate(attempt.getAnswer(), 80))
                    .append("；结果：").append(attempt.getResult()).append("\n");
        }
        if (!anyAttempt) {
            sb.append("- 暂无\n");
        }

        // 最近步骤：避免重复讲解或重复出题；资料和错题保留更多内容
        List<CoachStep> steps = runStore.steps(run.getId());
        sb.append("最近步骤：\n");
        for (int i = Math.max(0, steps.size() - 6); i < steps.size(); i++) {
            CoachStep step = steps.get(i);
            int limit = switch (step.getType()) {
                case MATERIAL, MISTAKE -> 800;
                case HINT -> 300;
                default -> 160;
            };
            sb.append("- ").append(step.getType()).append("：")
                    .append(CoachText.truncate(step.getContent(), limit)).append("\n");
        }
        List<ChatMessage> feedback = messages.findTop4BySessionIdAndRoleOrderByIdDesc(run.getSessionId(), "user");
        if (!feedback.isEmpty()) {
            sb.append("学习者最近的提问与意见：\n");
            for (ChatMessage message : feedback.reversed()) {
                sb.append("- ").append(CoachText.truncate(message.getContent(), 500)).append("\n");
            }
        }
        return sb.toString();
    }

    public String conversation(CoachRun run, KnowledgePoint point) {
        StringBuilder context = new StringBuilder(build(run, point));
        Question pending = run.getPendingQuestionId() == null ? null
                : questionRepository.findById(run.getPendingQuestionId()).orElse(null);
        if (pending != null) {
            context.append("\n当前题目：").append(CoachText.truncate(pending.getPrompt(), 1200))
                    .append("\n选项：").append(CoachText.truncate(pending.getOptionsJson(), 1200)).append("\n");
        }
        attemptRepository.findLatestInSession(run.getSessionId()).ifPresent(attempt ->
                questionRepository.findById(attempt.getQuestionId()).ifPresent(question -> context
                        .append("\n最近已判分的题目：").append(CoachText.truncate(question.getPrompt(), 1200))
                        .append("\n选项：").append(CoachText.truncate(question.getOptionsJson(), 1200))
                        .append("\n学习者的答案：").append(CoachText.truncate(attempt.getAnswer(), 800))
                        .append("\n判分：").append(attempt.getResult())
                        .append("\n参考答案：").append(CoachText.truncate(question.getExpectedAnswer(), 800))
                        .append("\n作答反馈：").append(CoachText.truncate(attempt.explanationFor(question), 1200))
                        .append("\n")));
        return context.toString();
    }
}

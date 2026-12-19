package com.masterypath.learning.outline.draft.planning;

import com.masterypath.learning.entity.LearningPath;
import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStep;
import com.masterypath.learning.outline.draft.service.OutlineDraftRunStore;
import com.masterypath.learning.repository.LearningPathRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 组装给大纲规划模型的上下文：主题、澄清回答、当前草稿、修改要求、最近步骤。 */
@Component
@RequiredArgsConstructor
public class OutlineDraftContextBuilder {

    private final LearningPathRepository pathRepository;
    private final OutlineDraftRunStore runStore;

    public String build(OutlineDraftRun run) {
        LearningPath path = pathRepository.findById(run.getPathId()).orElse(null);
        StringBuilder sb = new StringBuilder();
        sb.append("学习主题：").append(path == null ? "未知" : path.getTopic()).append("\n");
        sb.append("学习目标：").append(path == null || path.getGoal() == null || path.getGoal().isBlank()
                ? "未指定" : path.getGoal()).append("\n");
        sb.append("澄清回答：").append(blankToNone(run.getResponsesJson())).append("\n");
        sb.append("当前草稿：").append(blankToNone(run.getPlanJson())).append("\n");
        sb.append("用户最新修改要求：").append(blankToNone(run.getRevisionRequest())).append("\n");

        List<OutlineDraftStep> steps = runStore.steps(run.getId());
        sb.append("最近步骤：\n");
        for (int i = Math.max(0, steps.size() - 6); i < steps.size(); i++) {
            OutlineDraftStep step = steps.get(i);
            sb.append("- ").append(step.getType()).append("：")
                    .append(truncate(step.getContent(), 200)).append("\n");
        }
        return sb.toString();
    }

    private static String blankToNone(String value) {
        return value == null || value.isBlank() ? "无" : truncate(value, 4000);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.strip();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}

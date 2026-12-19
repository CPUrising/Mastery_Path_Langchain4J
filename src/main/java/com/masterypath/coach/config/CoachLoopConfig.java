package com.masterypath.coach.config;

import com.masterypath.agent.AgentAction;
import com.masterypath.agent.AgentContextBuilder;
import com.masterypath.agent.AgentLoop;
import com.masterypath.agent.AgentPlanner;
import com.masterypath.agent.AgentRunOperations;
import com.masterypath.coach.CoachText;
import com.masterypath.coach.action.CreateQuestionAction;
import com.masterypath.coach.action.ExplainAction;
import com.masterypath.coach.action.FinishAction;
import com.masterypath.coach.action.HintAction;
import com.masterypath.coach.action.ReviewMistakesAction;
import com.masterypath.coach.action.SearchAction;
import com.masterypath.coach.domain.CoachRun;
import com.masterypath.coach.domain.CoachStatus;
import com.masterypath.coach.planning.CoachContextBuilder;
import com.masterypath.coach.planning.CoachDecision;
import com.masterypath.coach.planning.CoachPlanner;
import com.masterypath.coach.service.CoachRunStore;
import com.masterypath.coach.service.CoachTargetResolver;
import com.masterypath.learning.entity.KnowledgePoint;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** 把 Coach 的动作、规划器和状态管理装配成一个可插拔 AgentLoop。 */
@Configuration
public class CoachLoopConfig {

    @Bean
    public List<AgentAction<CoachRun, CoachDecision>> coachActions(
            ExplainAction explain,
            SearchAction search,
            ReviewMistakesAction review,
            HintAction hint,
            CreateQuestionAction create,
            FinishAction finish) {
        return List.of(explain, search, review, hint, create, finish);
    }

    @Bean
    public AgentPlanner<CoachDecision> coachAgentPlanner(CoachPlanner planner) {
        return planner::decide;
    }

    @Bean
    public AgentContextBuilder<CoachRun> coachAgentContextBuilder(
            CoachTargetResolver resolver, CoachContextBuilder builder) {
        return run -> {
            KnowledgePoint point = resolver.findPoint(run.getKnowledgePointId()).orElse(null);
            return point == null ? "当前知识点不存在。" : builder.build(run, point);
        };
    }

    @Bean
    public AgentRunOperations<CoachRun> coachRunOperations(
            CoachRunStore runStore, CoachTargetResolver resolver) {
        return new AgentRunOperations<>() {
            @Override public boolean isRunning(CoachRun run) {
                return run.getStatus() == CoachStatus.RUNNING;
            }

            @Override public boolean isTerminal(CoachRun run) {
                return run.getStatus().isTerminal();
            }

            @Override public boolean hasExceededMaxSteps(CoachRun run) {
                return run.getStepCount() >= run.getMaxSteps();
            }

            @Override public boolean shouldStop(CoachRun run) {
                // 每轮决策前读最新知识点：掌握度达标或知识点删除即停止
                KnowledgePoint point = resolver.findPoint(run.getKnowledgePointId())
                        .orElse(null);
                if (point == null) {
                    runStore.fail(run, "知识点已不存在。");
                    return true;
                }
                if (!run.isReview() && point.getMastery() >= run.getMasteryTarget()) {
                    runStore.complete(run,
                            "已达到掌握目标（" + CoachText.pct(point.getMastery()) + "%）。");
                    return true;
                }
                if (run.getStepCount() >= run.getMaxSteps()) {
                    runStore.complete(run, "已达到最大步数。");
                    return true;
                }
                return false;
            }

            @Override public void complete(CoachRun run, String reason) {
                runStore.complete(run, reason);
            }

            @Override public void fail(CoachRun run, String message) {
                runStore.fail(run, message);
            }

            @Override public void save(CoachRun run) {
                runStore.save(run);
            }
        };
    }

    @Bean
    public AgentLoop<CoachRun, CoachDecision> coachAgentLoop(
            AgentPlanner<CoachDecision> planner,
            AgentContextBuilder<CoachRun> contextBuilder,
            AgentRunOperations<CoachRun> operations,
            List<AgentAction<CoachRun, CoachDecision>> actions) {
        return new AgentLoop<>(planner, contextBuilder, operations, actions);
    }
}

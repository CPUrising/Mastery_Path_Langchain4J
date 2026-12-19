package com.masterypath.learning.outline.draft.config;

import com.masterypath.agent.AgentAction;
import com.masterypath.agent.AgentContextBuilder;
import com.masterypath.agent.AgentLoop;
import com.masterypath.agent.AgentPlanner;
import com.masterypath.agent.AgentRunOperations;
import com.masterypath.learning.outline.draft.action.AskClarifyAction;
import com.masterypath.learning.outline.draft.action.GenerateDraftAction;
import com.masterypath.learning.outline.draft.action.ReviseDraftAction;
import com.masterypath.learning.outline.draft.domain.OutlineDraftDecision;
import com.masterypath.learning.outline.draft.domain.OutlineDraftRun;
import com.masterypath.learning.outline.draft.domain.OutlineDraftStatus;
import com.masterypath.learning.outline.draft.planning.OutlineDraftContextBuilder;
import com.masterypath.learning.outline.draft.planning.OutlineDraftPlanner;
import com.masterypath.learning.outline.draft.service.OutlineDraftRunStore;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** 把大纲草稿的三个动作装配到通用 AgentLoop。 */
@Configuration
public class OutlineDraftLoopConfig {

    @Bean
    public List<AgentAction<OutlineDraftRun, OutlineDraftDecision>> outlineDraftActions(
            AskClarifyAction askClarify,
            GenerateDraftAction generateDraft,
            ReviseDraftAction reviseDraft) {
        return List.of(askClarify, generateDraft, reviseDraft);
    }

    @Bean
    public AgentPlanner<OutlineDraftDecision> outlineDraftAgentPlanner(OutlineDraftPlanner planner) {
        return planner::decide;
    }

    @Bean
    public AgentContextBuilder<OutlineDraftRun> outlineDraftAgentContextBuilder(
            OutlineDraftContextBuilder builder) {
        return builder::build;
    }

    @Bean
    public AgentRunOperations<OutlineDraftRun> outlineDraftOperations(
            OutlineDraftRunStore runStore) {
        return new AgentRunOperations<>() {
            @Override public boolean isRunning(OutlineDraftRun run) {
                return run.getStatus() == OutlineDraftStatus.RUNNING;
            }

            @Override public boolean isTerminal(OutlineDraftRun run) {
                return run.getStatus().isTerminal();
            }

            @Override public boolean hasExceededMaxSteps(OutlineDraftRun run) {
                return run.getStepCount() >= run.getMaxSteps();
            }

            @Override public void complete(OutlineDraftRun run, String reason) {
                runStore.complete(run, reason);
            }

            @Override public void fail(OutlineDraftRun run, String message) {
                runStore.fail(run, message);
            }

            @Override public void save(OutlineDraftRun run) {
                runStore.save(run);
            }
        };
    }

    @Bean
    public AgentLoop<OutlineDraftRun, OutlineDraftDecision> outlineDraftAgentLoop(
            AgentPlanner<OutlineDraftDecision> planner,
            AgentContextBuilder<OutlineDraftRun> contextBuilder,
            AgentRunOperations<OutlineDraftRun> operations,
            List<AgentAction<OutlineDraftRun, OutlineDraftDecision>> actions) {
        return new AgentLoop<>(planner, contextBuilder, operations, actions);
    }
}

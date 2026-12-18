package com.masterypath.agent;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 可配置的通用 Agent 循环。
 *
 * <p>核心流程：读取当前状态 → 调用规划器 → 根据 action 找到可插拔动作 →
 * 执行动作 → 判断是否需要等待输入 → 继续或返回。
 *
 * <p>此层不包含业务逻辑；不同业务只提供不同的动作列表、上下文和决策模型。
 */
public final class AgentLoop<R, D extends AgentDecision> {

    private final AgentPlanner<D> planner;
    private final AgentContextBuilder<R> contextBuilder;
    private final AgentRunOperations<R> operations;
    private final Map<String, AgentAction<R, D>> actions;

    public AgentLoop(AgentPlanner<D> planner,
                     AgentContextBuilder<R> contextBuilder,
                     AgentRunOperations<R> operations,
                     List<AgentAction<R, D>> actions) {
        this.planner = planner;
        this.contextBuilder = contextBuilder;
        this.operations = operations;
        this.actions = actions.stream().collect(Collectors.toUnmodifiableMap(
                AgentAction::type, Function.identity()));
    }

    /** 推进循环；遇到等待输入或终态时返回，不占用后台线程。 */
    public void advance(R run) {
        while (operations.isRunning(run)) {
            if (operations.isTerminal(run)) {
                return;
            }
            if (operations.shouldStop(run)) {
                return;
            }
            if (operations.hasExceededMaxSteps(run)) {
                operations.complete(run, "已达到最大步数。");
                return;
            }

            D decision;
            try {
                decision = planner.decide(contextBuilder.build(run));
            } catch (RuntimeException e) {
                operations.fail(run, "决策失败：" + e.getMessage());
                return;
            }

            if (decision == null || decision.action() == null) {
                operations.fail(run, "Agent 未返回有效动作。");
                return;
            }

            AgentAction<R, D> action = actions.get(decision.action());
            if (action == null) {
                operations.fail(run, "未注册动作：" + decision.action());
                return;
            }

            try {
                action.execute(run, decision);
                operations.save(run);
            } catch (RuntimeException e) {
                operations.fail(run, "动作执行失败：" + decision.action()
                        + "：" + e.getMessage());
                return;
            }

            if (action.blocksForInput()
                    || operations.isTerminal(run)
                    || !operations.isRunning(run)) {
                return;
            }
        }
    }
}

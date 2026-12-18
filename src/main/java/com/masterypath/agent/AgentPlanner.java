package com.masterypath.agent;

/** 模型或规则规划器：把当前上下文转为一个动作决策。 */
@FunctionalInterface
public interface AgentPlanner<D extends AgentDecision> {
    D decide(String context);
}

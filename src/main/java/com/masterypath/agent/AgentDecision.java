package com.masterypath.agent;

/** 所有模型决策的最小协议：决策只需要告诉循环「要执行哪个动作」。 */
public interface AgentDecision {

    String action();
}

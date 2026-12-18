package com.masterypath.agent;

/**
 * AgentLoop 对工作流基础设施的最小依赖。
 * 具体实现负责数据库、步骤持久化和状态更新。
 */
public interface AgentRunOperations<R> {

    boolean isRunning(R run);

    boolean isTerminal(R run);

    boolean hasExceededMaxSteps(R run);

    /** 每轮决策之前执行业务级停止检查；返回 true 表示本轮不再继续。 */
    default boolean shouldStop(R run) {
        return false;
    }

    void complete(R run, String reason);

    void fail(R run, String message);

    void save(R run);
}

package com.masterypath.agent;

/** 业务上下文构造器：把 run 当前状态转为模型可读文本。 */
@FunctionalInterface
public interface AgentContextBuilder<R> {
    String build(R run);
}

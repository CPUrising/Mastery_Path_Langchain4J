package com.masterypath.agent;

/**
 * 一个可插拔的 Agent 动作。
 *
 * <p>例如：EXPLAIN、SEARCH、CREATE_QUESTION 分别对应一个 Action。
 * 新增动作时只新增实现类并注册，不修改通用 AgentLoop。
 *
 * @param <R> 业务运行对象，例如 CoachRun、OutlineDraftRun
 * @param <D> 业务决策对象，例如 CoachDecision、OutlineDraftDecision
 */
public interface AgentAction<R, D> {

    /** 与模型 decision.action 对应的名字。 */
    String type();

    /** 该动作执行后是否需要等待用户输入；true 则本次循环暂停。 */
    boolean blocksForInput();

    /** 执行动作本身：写步骤、更新业务数据、调整生命周期状态。 */
    void execute(R run, D decision);
}

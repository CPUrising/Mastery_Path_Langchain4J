# MasteryPath · 第三部分：设计细化与实现（交付物索引）

> 课程：系统分析与设计 · 2026–2027 学年第一学期 · 作业三（第三部分：设计细化与实现，权重 30%）
> 团队：王君逸、程攀、卫梓豪、王沛璁
> 交付物对象：当前仓库的 MasteryPath（LangChain4j 版）——以知识地图为中心的掌握式学习智能体
> 上一版基线：`MasteryPath_JAVA` 仓库的 `docs/design/`（第二部分的细化设计）；本目录记录自第二部分以来的设计演进与第三部分实现

## 工件 ↔ 作业要求（§3 交付物）对照

| 序号 | 交付物（作业 §3） | 本目录文件 | 主要形式 |
| --- | --- | --- | --- |
| 1 | 总结（约 500 词） | [01-summary.md](01-summary.md) | 叙述 |
| 2 | 细化设计 | [02-refined-design.md](02-refined-design.md) | 逻辑 / 部署 / 技术架构图、质量属性、关键决策与备选、自第二部分以来的变更日志 |
| 3 | 原型与 PoC | [03-prototype-poc.md](03-prototype-poc.md) | 运行说明（Docker Compose / 本地 JDK）、实现覆盖与省略清单 |
| 4 | PoC 评估 | [04-poc-evaluation.md](04-poc-evaluation.md) | 待验证假设 → 评估方法 → 证据与结果 → 对设计的影响 |
| 5 | 向生产系统推进的进展 | [05-production-progress.md](05-production-progress.md) | 已完成 / 未完成 / 进一步开发计划 |
| 6 | 智能体开发反思 | [06-agentic-development-reflection.md](06-agentic-development-reflection.md) | AI 编码与智能体开发实践、验证方式、有效与无效之处 |
| 7 | 未决问题与风险 | [07-open-issues-risks.md](07-open-issues-risks.md) | 风险登记册、开放问题、假设清单 |
| 8 | AI 工具反思 | [08-ai-tools-reflection.md](08-ai-tools-reflection.md) | 工具清单、贡献、局限与批判性评估 |
| 9 | 团队成员贡献 | [09-team-contributions.md](09-team-contributions.md) | 按设计 / 开发 / 评估 / 整体方案维度 |

## 展示材料

- 10 分钟展示 + 2 分钟问答逐段讲稿、现场演示操作卡与问答速答卡：[presentation-script.md](presentation-script.md)

## 阅读顺序

```
01 总结（先看结论与变化）
  └─► 02 细化设计（架构与决策；与上一版 docs/design/ 对照阅读）
        ├─► 03 原型与 PoC（怎么跑、做了什么、没做什么）
        ├─► 04 PoC 评估（哪些假设被验证、证据是什么、如何影响设计）
        └─► 05 向生产推进的进展 / 07 未决问题与风险
              ├─► 06 智能体开发反思
              ├─► 08 AI 工具反思
              └─► 09 团队贡献
```

## 证据约定

- 图表统一使用 **Mermaid**，可在 GitHub / VS Code / Typora 中直接渲染。
- 代码证据写成 `相对仓库根的路径` 或 `路径:行号`，便于逐条复核；**以当前仓库代码为准**。
- 尚未有实测数据的结论一律标注「待验证 / 待回填」，不把推断写成结果（清单见 [04-poc-evaluation.md](04-poc-evaluation.md) 与 [07-open-issues-risks.md](07-open-issues-risks.md)）。
- 本文档描述当前仓库（Spring Boot + LangChain4j + Redis + Milvus + SQLite + 静态前端）；`MasteryPath_JAVA` 仅作为第二部分基线与变更对照，不描述其内容。

## 一页速览

| 维度 | 结论 |
| --- | --- |
| 核心命题 | 教学决策交给模型，**能否推进交给可判定的规则与持久化状态**（掌握度、门槛、SM-2 排期、状态机） |
| 相对第二部分的架构变化 | ① 智能体框架由手写 `adapter.llm` 适配层改为 **LangChain4j**（AiServices 流式对话 + 工具）；② 编排拆成**通用可插拔 `AgentLoop`**（教练 6 动作 / 大纲草稿 3 动作）；③ 存储从「单聚合 JSON + CAS」改为**规范化关系表 + JPA + Flyway**；④ 对话记忆从 SQLite 消息表升级为 **Redis 窗口记忆（40 条 / 30 天）**；⑤ 向量检索由内存点积改为 **Milvus**；⑥ 前端由独立 Next.js 进程改为**后端直接提供的单页静态应用**；⑦ 模型配置从 `settings.json` 改为**库表 + 页面配置**；⑧ 新增**多模态附件答疑**与**资料库分组** |
| 实现规模 | 18 张表（Flyway V1–V12，含 1 个 Java 迁移）、42 个 REST 处理方法、6 个教练动作、3 个大纲草稿动作、2 个导师工具、3 个判分器（choice/short/open） |
| 运行方式 | `docker compose up -d --build`（app + redis + 可选 etcd/minio/milvus）或 JDK 21 本地 `./mvnw.cmd spring-boot:run`，浏览器打开 `http://localhost:8080` |
| 验证现状 | 10 个测试类、46 个 `@Test` 用例；2026-12-20 本地实跑 `.\mvnw.cmd test`：**46 通过 / 0 失败 / 0 错误 / 0 跳过**（明细与未覆盖项见 04） |
| 当前定位 | 单用户、本地优先的可运行原型；多用户鉴权、水平扩展与模型质量标定不在本期（见 05 / 07） |

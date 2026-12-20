# 09 · 团队成员贡献

> 对应《期末项目.md》§3 交付物 9：每位成员在**设计、开发、评估及整体解决方案**中的贡献。
> 本次仅按作业要求重新组织呈现，**贡献比例与既有分工不变**：每位成员的主笔范围、评审角色与投入沿用上一版，具体比例以团队最终确认为准。

## 1. 按作业要求的四个维度

| 成员 | 贡献比例 | 设计 | 开发 | 评估 | 整体解决方案 |
| --- | --- | --- | --- | --- | --- |
| **程攀** | 25% | 领域模型与规则边界：知识点 / 掌握度 / 判分 / 复习的数据与不变量；关系表 schema 与 Flyway 迁移方案；[02](02-refined-design.md) 的领域与数据模型部分 | 学习域实现与核对：实体 / Repository、Flyway 迁移（V1–V12）、`MasteryPolicy`、`ReviewScheduler`、判分器（`ChoiceGrader` / `ShortAnswerGrader` / `OpenGrader` / `ModelAnswerGrader`）、`LearningService` | 领域规则单测与边界用例设计（`ReviewSchedulerTest` 10 用例、`LearningApiTest`）；判分与复习规则的核对 | [02](02-refined-design.md) 的规则/模型部分、[07](07-open-issues-risks.md) 中的规则风险与假设；设计一致性评审 |
| **王君逸** | 25% | 智能体与交互架构：通用 `AgentLoop` 抽象、教练动作集与状态机、大纲草稿循环、提示词与工具边界、模型接入与配置方案；[02](02-refined-design.md) 的智能体与决策部分 | 智能体与模型接入实现核对：`agent/*`、`coach/planning` 与 `coach/action`、`OutlineDraft*`、`TutorAssistant` / `CoachAssistant`、`CoachToolProvider`、`OpenAiModelProvider`、`RuntimeModels`、`ModelSettings` | 规划器与流程测试设计（`CoachPlannerTest` 11 用例、`OutlineDraftPlannerTest` 5 用例、`CoachApiTest`、`OutlineDraftApiTest`）；协议与护栏验证口径 | [06](06-agentic-development-reflection.md)、[08](08-ai-tools-reflection.md)；模型接入、智能体决策与交付文档评审 |
| **卫梓豪** | 25% | 前端体验与部署：学习空间 / 资料库 / 路径详情 / 教练面板 / 模型设置的信息结构；部署形态（Dockerfile、Compose、本地 JDK 运行）；[02](02-refined-design.md) 的部署与前端部分 | 前端与部署实现：`static/index.html`、`workspace.css`、`coach-learning.js`、`landscape.js`、`model-settings.js/css`；`Dockerfile`、`docker-compose.yml`、`README.md`；附件交互与 SSE 客户端对接 | 流式与附件端到端用例核对（`ChatStreamingTest`、`CoachApiTest` 附件与换题路径）；演示环境准备与演示脚本 | [01](01-summary.md)、[03](03-prototype-poc.md)、[05](05-production-progress.md) 的部署/体验/演进部分；演示与备用录屏方案 |
| **王沛璁** | 25% | 质量与评估：质量属性场景、验收口径、PoC 假设与判据；风险登记与未决问题组织；交付物索引与一致性规范 | 模型设置与测试基础设施核对：`ModelSettingsApiTest`（假提供方）、测试内存数据库与记忆替身的统一做法；[07](07-open-issues-risks.md) 的追踪关系 | 实际执行 `.\mvnw.cmd test` 并整理结果（46/46 通过，2026-12-20）；覆盖缺口清单（C-01～C-06）；核对文中数字与代码路径 | 交付物索引 [README](README.md)、[04](04-poc-evaluation.md)、[07](07-open-issues-risks.md)、[09](09-team-contributions.md)；最终提交一致性校对 |

## 2. 按《期末项目.md》§3 九项交付物

| 序号 | 交付物 | 主要贡献成员 | 具体贡献 | 评审 / 确认 |
| --- | --- | --- | --- | --- |
| 1 | 总结（约 500 词） | 卫梓豪（主笔） | [01-summary.md](01-summary.md)：构建内容、设计演变、当前状态 | 王君逸、程攀 |
| 2 | 细化设计 | 程攀、王君逸（主笔） | [02-refined-design.md](02-refined-design.md)：逻辑/部署/技术架构、ER、关键决策与备选、自第二部分以来的变更日志 | 卫梓豪、王沛璁 |
| 3 | 原型与 PoC | 卫梓豪（主笔）、全员实现 | [03-prototype-poc.md](03-prototype-poc.md) 与仓库可运行代码；运行说明、实现覆盖与省略清单 | 全员 |
| 4 | PoC 评估 | 王沛璁（主笔） | [04-poc-evaluation.md](04-poc-evaluation.md)：设计假设、评估方法、实跑结果、对方案的影响与未验证项 | 全员 |
| 5 | 向生产系统推进的进展 | 卫梓豪、王沛璁（主笔） | [05-production-progress.md](05-production-progress.md)：已完成、仍缺什么及原因、分阶段推进计划 | 程攀 |
| 6 | 智能体开发反思 | 王君逸（主笔） | [06-agentic-development-reflection.md](06-agentic-development-reflection.md)：AI 编码与 harness、迭代结果、有效与无效做法 | 王沛璁 |
| 7 | 未决问题与风险 | 王沛璁（主笔） | [07-open-issues-risks.md](07-open-issues-risks.md)：风险登记册、未决问题、实验计划与假设清单 | 全员 |
| 8 | AI 工具反思 | 王君逸、王沛璁（主笔） | [08-ai-tools-reflection.md](08-ai-tools-reflection.md)：AI 工具贡献、优势与局限、批判性评估 | 全员 |
| 9 | 团队成员贡献 | 全员确认 | 本文件 [09-team-contributions.md](09-team-contributions.md)；展示材料另见 [presentation-script.md](presentation-script.md) 与 `ppt/MasteryPath-展示与演示/` | 全员 |

## 3. 协作方式

- **两条评审线并行**：结构线（程攀 + 王君逸：领域规则与智能体状态机是否自洽）与体验 / 验证线（卫梓豪 + 王沛璁：界面与部署能否兑现、是否可测可复现）。任一否决则修改后再定稿。
- **证据优先**：文档中的阈值、数量、接口路径与测试结果都要求能在仓库找到出处；实际运行测试后再回填真实数字（46 条通过），未跑过的路径写明「未验证」，而不是统一写成「已完成」。
- **小步迭代与可回滚**：提交历史按功能小步推进（Day 基线 → RAG → 教练 → 循环重构 → 大纲草稿 → 模型设置 → 判分 / 前端 → 附件），每个阶段可以独立验证或回退；这对 AI 辅助开发尤其重要。
- **设计决策有记录、有备选**：[02](02-refined-design.md) §6 的备选与否决表延续第二部分 ADR 的做法，答辩问题集中在「为什么不那样做」，提前把答案留在文档里。
- **交付前一致性校对**：检查了数字与代码的一致性（例如测试注解数与可执行用例数；可执行 `@Test` 为 46，3 个 `@TestConfiguration` 不计入）、证据路径是否真实存在、未验证项是否被误写成已验证。

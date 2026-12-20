# 09 · 团队成员贡献

> 对应作业 §3 交付物 9：每位成员在设计、开发、评估及整体解决方案中的贡献。
> 说明：分工延续第一部分（SRS）与第二部分设计文档中的角色，结合本仓库可见提交记录（`Weizihao-2006`、`cpurising`）与本目录文档主笔情况整理；最终分工与贡献比例以团队确认为准。

## 1. 按维度

| 成员 | 设计（架构 / 领域 / 交互） | 开发（第三部分实现） | 评估与验证 | 整体解决方案 / 交付 |
| --- | --- | --- | --- | --- |
| **程攀** | 领域模型与规则边界：知识点/掌握度/判分/复习的数据与不变量；关系表 schema 与迁移方案评审；[02](02-refined-design.md) 的领域与数据模型部分 | 学习域实现与核对：实体/Repository、Flyway 迁移（V1–V12）、`MasteryPolicy`、`ReviewScheduler`、判分器（`ChoiceGrader`/`ShortAnswerGrader`/`OpenGrader`/`ModelAnswerGrader`）、`LearningService` | 领域规则单测与边界用例设计（`ReviewSchedulerTest` 10 用例、`LearningApiTest`）；判分/复习规则的核对 | [02](02-refined-design.md)、[07](07-open-issues-risks.md) 风险与假设中的规则部分 |
| **王君逸** | 智能体与交互架构：通用 `AgentLoop` 抽象、教练动作集与状态机、大纲草稿循环、提示词与工具边界、模型接入与配置方案；[02](02-refined-design.md) 的智能体/决策部分 | 智能体与模型接入实现核对：`agent/*`、`coach/planning` 与 `coach/action`、`OutlineDraft*`、`TutorAssistant`/`CoachAssistant`、`CoachToolProvider`、`OpenAiModelProvider`、`RuntimeModels`、`ModelSettings` | 规划器与流程测试设计（`CoachPlannerTest` 11 用例、`OutlineDraftPlannerTest` 5 用例、`CoachApiTest`、`OutlineDraftApiTest`）；协议/护栏验证口径 | [06](06-agentic-development-reflection.md)、[08](08-ai-tools-reflection.md)；模型接入与交付文档评审 |
| **卫梓豪** | 前端体验与部署：学习空间/资料库/路径/教练面板/模型设置的信息结构；部署形态（Dockerfile、Compose、本地 JDK 运行）；[02](02-refined-design.md) 的部署与前端部分 | 前端与部署实现：`static/index.html`、`workspace.css`、`coach-learning.js`、`landscape.js`、`model-settings.js/css`；`Dockerfile`、`docker-compose.yml`、`README.md`；附件交互与 SSE 客户端对接 | 流式与附件端到端用例核对（`ChatStreamingTest`、`CoachApiTest` 附件与换题路径）；演示环境准备与演示脚本 | [01](01-summary.md)、[03](03-prototype-poc.md)、[05](05-production-progress.md) 的部署/演进部分 |
| **王沛璁** | 质量与评估：质量属性场景、验收口径、PoC 假设与判据；风险登记与未决问题组织；交付物索引与一致性规范 | 模型设置与测试基础设施核对：`ModelSettingsApiTest`（假提供方）、测试内存数据库/记忆替身的统一做法；[07](07-open-issues-risks.md) 的追踪关系 | 实际执行 `.\mvnw.cmd test` 并整理结果（46/46 通过，2026-12-20）；覆盖缺口清单（C-01～C-06）；核对文中数字与代码路径 | 交付物索引 [README](README.md)、[04](04-poc-evaluation.md)、[07](07-open-issues-risks.md)、[09](09-team-contributions.md)；最终提交一致性校对 |

## 2. 按交付物（主笔 / 评审）

| 交付物文件 | 主笔 | 评审 / 校对 | 主要争议点（已解决） |
| --- | --- | --- | --- |
| [README](README.md) 索引 | 王沛璁 | 全员 | 是否把第二部分 `docs/design` 原样复制（否：只做基线与差异对照） |
| [01 总结](01-summary.md) | 卫梓豪 | 王君逸、程攀 | 摘要中是否声称 RAG 已验证（否：明确标为未验证） |
| [02 细化设计](02-refined-design.md) | 程攀、王君逸 | 卫梓豪、王沛璁 | 是否继续使用单聚合 JSON + CAS（否：改关系表，风险登记为 R-04）；教练是否用原生工具调用（否：保留自研循环，理由见 D-03） |
| [03 原型与 PoC](03-prototype-poc.md) | 卫梓豪 | 全员 | 是否提供公网试用地址/账号（否：无鉴权与明文密钥，登记 R-02） |
| [04 PoC 评估](04-poc-evaluation.md) | 王沛璁 | 全员 | 测试通过是否等于功能已验证（否：列出 H-09～H-12 未验证与 6 个覆盖缺口） |
| [05 向生产推进](05-production-progress.md) | 卫梓豪、王沛璁 | 程攀 | 是否本期做多用户/PostgreSQL（否：阶段 2，前置访问控制） |
| [06 智能体开发反思](06-agentic-development-reflection.md) | 王君逸 | 王沛璁 | 是否披露 AI 辅助导致的返工与覆盖缺口（是：作为反思证据） |
| [07 未决问题与风险](07-open-issues-risks.md) | 王沛璁 | 全员 | 高风险如何排序（R-02/R-03/R-07 优先；R-14 隐私作为产品边界） |
| [08 AI 工具反思](08-ai-tools-reflection.md) | 王君逸、王沛璁 | 全员 | 是否虚构工具使用比例（否：无日志则只按类别与产物评价） |
| [09 团队贡献](09-team-contributions.md) | 全员确认 | —— | 分工按「维度 × 交付物」记录，避免只写「前端/后端」两截 |

## 3. 协作方式（对交付质量的影响）

- **两条评审线并行**：结构线（程攀 + 王君逸：领域规则与智能体状态机是否自洽）与体验/验证线（卫梓豪 + 王沛璁：界面与部署能否兑现、是否可测可复现）。任一否决则修改后再定稿。
- **证据优先**：文档中的阈值、数量、接口路径与测试结果都要求能在仓库找到出处；实际运行测试后再回填真实数字（46 条通过），未跑过的路径写明「未验证」，而不是统一写成「已完成」。
- **小步迭代与可回滚**：提交历史按功能小步推进（Day 基线 → RAG → 教练 → 循环重构 → 大纲草稿 → 模型设置 → 判分/前端 → 附件），每个阶段可以独立验证或回退；这对 AI 辅助开发尤其重要。
- **设计决策有记录、有备选**：[02](02-refined-design.md) §6 的备选与否决表延续第二部分 ADR 的做法，答辩问题集中在「为什么不那样做」，提前把答案留在文档里。
- **交付前一致性校对**：检查了数字与代码的一致性（例如测试注解数与可执行用例数；可执行 `@Test` 为 46，3 个 `@TestConfiguration` 不计入）、证据路径是否真实存在、未验证项是否被误写成已验证。

# 06 · 智能体开发反思

> 对应作业 §3 交付物 6：在原型制作、实现和实验中如何使用 AI 编码或智能体开发；如何审查与验证 AI 生成的代码与输出；开发迭代及其结果；哪些有效、哪些无效；如适用，还包括 harness 设计与经验。
> 说明：本仓库（第三部分）没有为每次对话保留逐条 prompt 留痕；以下复盘以 **git 提交记录、代码结构、测试与团队实际迭代**为证据，不虚构未留存的对话细节。

## 1. 我们如何使用 AI 编码与智能体开发

| 环节 | 做法 | 产出 / 痕迹 |
| --- | --- | --- |
| 需求与设计细化 | 用对话式大模型对「第二部分设计的哪些部分适合迁移到 LangChain4j」做方案对比，人再按「单用户、本地优先、可测试」裁决 | 第三部分的 [02](02-refined-design.md) 决策表与 [07](07-open-issues-risks.md) |
| 代码骨架与样板 | AI 编码助手生成 Controller / DTO / JPA 实体 / Repository / Flyway 迁移 / LangChain4j 装配代码，人负责核对契约与边界 | `src/main/java/com/masterypath/**`、`src/main/resources/db/migration/*` |
| 交互式功能开发 | 每个小功能走「明确约束 → 生成/修改 → 编译 → 跑测试 → 人工审查 → 提交」，git 历史体现为连续小步提交 | `git log`：Day1–Day3 → 教练 → 大纲草稿 → 模型设置 → 判分/前端 → 附件 |
| 重构 | 由人识别「当前实现无法复用」，让 AI 辅助机械迁移与测试回归 | `566727f refactor:refactor agentloop into an interface for pluggable actions` |
| 测试与测试替身 | AI 生成 JUnit 用例与内嵌 `HttpServer` 的假 OpenAI 服务；人补关键断言（请求里有没有工具、答案是否泄露、状态是否不变） | 10 个测试类 46 用例，见 [04](04-poc-evaluation.md) |
| 前端 | AI 生成 `index.html` / CSS / 原生 JS 的视图与请求代码；人按页面流程核对交互与文案 | `src/main/resources/static/*` |
| 文档与交付物 | AI 辅助整理结构、生成图表草稿与一致性检查；结论与数字由人对照代码与实跑结果改写 | `docs/deliverables/*`、`README.md` |

**我们的「智能体开发」方式并不是让一个全自动 agent 端到端写完整系统**，而是：以 AI 编码助手为主要产能，以人类做范围裁决、契约审查与最终验证；把「规格/约束」写在前面，把「是否完成」交给可执行证据（编译、测试、实跑）。

## 2. 开发迭代及其结果（按仓库提交与设计演进）

| 迭代 | 触发问题 | AI 辅助做了什么 | 结果 / 验证 | 留下的经验 |
| --- | --- | --- | --- | --- |
| Day1–Day3 基础骨架 | 从零把第二部分设计迁到 Spring Boot + LangChain4j + SQLite/Redis | 生成实体、迁移、控制器、Redis `ChatMemoryStore`、判分策略雏形 | 形成可运行骨架；对应 `CoachApiTest`/`LearningApiTest` 的契约基础 | 先跑通最小链路（路径→题→判分→记忆）再扩功能 |
| 记忆修复（提交「完善模型不知道用户在组件中回答的问题」） | 学习者在页面题卡上作答，导师下一轮聊天不知道作答与判分结果 | 生成 `TutorMemoryNotifier` 与注入的 `UserMessage` 格式；补测试 | `cardAttemptIsVisibleInTutorMemory` 断言下一轮请求包含题干；未判分不补记 | AI 很会写「通知」代码，但「什么不该写入记忆」由人定（`ungraded` 跳过） |
| 资料库与前端（「Add RAG」「增加资料库功能，完善前端」） | 需要把上传文档作为讲解依据，并让学习空间/资料库/路径可视化 | 生成抽取、切块入库、检索、资料库 API 与页面 | `LibraryService`、`KnowledgeDocumentService`、`MilvusVectorStore`；**未形成自动化集成测试（已知缺口）** | 生成有外部依赖的链路时，AI 容易「代码写全」但测试绕开，需要人为补集成验证 |
| 教练循环（「增加自动化学习教练功能」） | 出题→作答→反馈不能只靠一轮聊天，需要多步、可暂停、有步数上限 | 生成 `CoachService`、`CoachPlanner`、6 个动作与测试 | `CoachApiTest` 7 用例覆盖暂停/作答/推进/完成、检索/错题/提示、换题与幂等 | 把状态机与动作先写成接口，再让 AI 填实现，评审成本大幅下降 |
| 循环重构（`566727f`） | 大纲草稿也需要「规划器 + 动作 + 暂停」循环，原实现写死在教练里 | 机械提取 `AgentLoop<R,D>`、`AgentAction`/`AgentPlanner`/`AgentContextBuilder`/`AgentRunOperations`，逐处替换并回归 | 同一内核同时驱动教练与大纲草稿；两套测试均通过 | **不要因为第一版能跑就接受硬编码**：第二个用例出现时再重构会贵 |
| 大纲生成改进（「improve the process of generating outline」） | 一次性生成无法吸收学习者基础与偏好；模型输出格式不稳定 | 生成草稿会话（澄清→草稿→修改→确认）、`OutlineDraftPlanner` 与 `OutlinePlanParser` 校验、假模型测试 | `OutlineDraftApiTest`、`OutlineDraftPlannerTest`、`OutlinePlanParserTest` | 让 AI 写「解析/拒绝分支」很有效，但校验边界（模块/知识点数量上限）需人统一（当前提示词 3–6 模块/2–5 知识点，解析器允许 1–8/1–10，见 R-11） |
| 模型设置入库（「configure model in app instead of yaml」） | 换模型要重启/改配置，演示与真实使用不便 | 生成 `model_provider`/`model_selection`/`library_embedding` 表、服务、页面对话框与测试 | `ModelSettingsApiTest` 断言发现、测试、应用、Key 不回显/不跨站转发、资料库绑定保持 | 涉及密钥与外部请求的代码必须人工逐行审查（本迭代重点审查了鉴权头与错误回显） |
| 判分与复习改进（「improve grader logic」「improve review algorithm」） | 纯规则判分误伤同义短答；旧排期与新掌握度不匹配 | 生成模型判分器（JSON 输出校验、失败回 `ungraded`）、SM-2 风格 `ReviewScheduler` 与 10 个单测 | `ModelAnswerGrader` + `CoachApiTest` 重试路径；`ReviewSchedulerTest` 全通过 | 让 AI 写边界用例（上限/下限/失败重置）命中率高；**质量标定不能交给 AI 口头保证** |
| 附件（「support uploading pics and files」） | 截图答疑、文档随问随读 | 生成 `ChatUploads` 校验与 `ChatAttachmentAugmentor`、SSE 事件、附件表与测试 | `CoachApiTest.attachmentTurn...` 验证魔数、字节、隔离下载、仅本轮注入 | AI 对「格式校验 + 大小边界」生成质量较好；对「记忆里要不要保留图片」这种产品取舍需人决定 |
| 交付物文档 | 需要把实现证据写成交付物 | AI 生成章节结构、Mermaid 草稿、表格初稿；人补行号、核对测试数与结果、删除无证据断言 | `docs/deliverables/*`；46 条测试实跑后回填真实数字 | AI 文档最大的风险是「读起来对但没证据」；所有结论回到代码与实跑 |

## 3. 我们如何审查与验证 AI 生成的代码与输出

```mermaid
flowchart LR
    A["约束与验收标准<br/>（先写清不变量）"] --> B["AI 生成/修改代码"]
    B --> C["编译<br/>(mvnw compile)"]
    C --> D["自动化测试<br/>46 契约/单元用例 + 假模型"]
    D --> E["人工审查<br/>领域规则 / 安全边界 / 依赖 API"]
    E --> F{"通过？"}
    F -- 否 --> B
    F -- 是 --> G["小步提交<br/>可回滚"]
    G --> H["未验证项登记<br/>04 覆盖缺口 / 07 风险"]
```

| 机制 | 具体做法 | 拦住过什麼类型的问题 |
| --- | --- | --- |
| 假模型即契约 | 内嵌 HTTP 假服务记录**真实请求体**，断言「请求中是否有 `tools`」「是否含标准答案」「附件是否只在第一轮」 | 模型看到不该看的内容、工具被错误挂载、附件被重复塞进上下文 |
| 状态前后对比 | 对失败路径断言「`CoachRunView` 与调用前完全相等」、`review_due_at == null`、尝试记录条数 | 未判分却扣分/记账的半成功状态 |
| 独立内存数据库 | 测试用 `jdbc:sqlite:file:<name>?mode=memory&cache=shared`；`InMemoryChatMemoryStore` 替代 Redis | 测试互相污染、依赖外部服务导致不可重复 |
| 结构校验单测 | 对解析器喂代码块围栏、缺字段、非法枚举、歧义选项 | AI 生成的「宽松解析」把脏数据放进系统 |
| 人工逐行审查（安全/密钥） | 模型设置、上传下载、鉴权头、错误消息、日志 | 密钥回显、跨地址转发、路径穿越、错误信息泄漏上游响应 |
| 实跑验证 | 本次交付前执行 `.\mvnw.cmd test`，以 Surefire 报告为准填写数字 | 文档/口头「应该能过」与实际 46/46 的差异 |
| 显式登记未验证 | RAG、Redis 真实读写、Compose、真实模型与性能全部标注「未验证」 | 避免把「代码已写」当成「功能已验证」（见 [04](04-poc-evaluation.md) 与 [07](07-open-issues-risks.md)） |

## 4. 哪些有效、哪些无效

**有效：**

1. **约束前置**：在要求 AI 改代码前先写明「不能做什么」（不改无关文件、不引入新依赖、不把密钥写日志、未判分不写库、保持现有 API 兼容），返工率明显低于开放式提问。例如把「`ungraded` 不落库」写进提示后，生成的 `recordAnswer` 分支即符合预期，再由测试钉死。
2. **把大目标拆成一次可验证的小步**：仓库历史从 Day1→RAG→教练→重构→草稿→模型设置→判分→附件，每次都能跑测试和提交；比一次性要求「做一个学习平台」可控。
3. **让 AI 生成测试替身与边界用例**：假 OpenAI 服务、成组的 SM-2 边界用例这类「结构清晰但枯燥」的活，AI 产出质量高且直接进入回归。
4. **重构交给 AI 做机械迁移、人做边界决策**：`AgentLoop` 抽离后两套业务流程共用，靠人工先定接口再让 AI 批量替换。
5. **代码是唯一的事实来源**：文档中的数量、阈值、事件名均从代码与测试结果核对；本目录写「46 条测试」指可执行的 `@Test`（检索 `@Test` 会额外命中 3 个 `@TestConfiguration`，实际以 Surefire 报告 46 条为准）。

**无效或需要警惕：**

1. **「能编译 + 看起来合理」远不等于正确**：最典型的是测试覆盖错觉——46 条全部通过，但 RAG、真实 Redis、Compose、真实模型质量完全未覆盖。AI 不会主动区分「已证明」与「未测试」，必须由人维护验证矩阵。
2. **默认实现倾向写死而非可扩展**：教练循环第一版把流程写在服务方法里（提交 `566727f` 前），第二个流程出现就必须重构；AI 倾向于把当前需求直接翻译成代码，缺乏「这里需要扩展点」的判断。
3. **校验边界与提示词漂移**：提示词写「3–6 个模块、每模块 2–5 个知识点」，而 `OutlinePlanParser` 接受 1–8 个模块、1–10 个知识点。两者不一致不会让测试失败（各自单独看都对），但会让模型行为与校验口径漂移——AI 生成文档/代码时容易忽略这类跨文件一致性。
4. **日志/文案与安全细节**：AI 容易回显上游错误体或详细异常（可能含凭据），生成代码时需人工约束「错误消息不回显上游响应、Key 不进入日志/视图」。本项目在模型设置视图中只返回 `hasApiKey`，并在测试中断言 Key 不出现。
5. **文档漂移**：AI 生成的文档容易「多写结论少给证据」；本目录要求每条断言可落到代码或实跑结果，不确定的一律标注「未验证」。

## 5. Harness（测试与约束装置）的设计经验

本项目的 harness 不是自研的自治编码代理，而是让「AI 编码 → 可验证」快速闭环的一组测试与约束装置；作业中的「harness engineering（可选）」我们按此理解分享：

| 组成 | 设计 | 为什么有效 |
| --- | --- | --- |
| 假模型 HTTP 服务 | `CoachApiTest` / `ChatStreamingTest` / `ModelSettingsApiTest` 各自启一个 `HttpServer`，返回预置 SSE 与非流式 JSON；把收到的请求存入 `AtomicReference` 供断言 | 不花真钱、不依赖网络、可断言**模型实际看到的上下文**（这是审查智能体行为最有效的证据） |
| 记忆替身 | `@Import(MemoryConfig.class)` 用 `@Primary InMemoryChatMemoryStore` 覆盖 `RedisChatMemoryStore` | 让几十个集成测试在无 Redis 环境可跑 |
| 数据库隔离 | 每个测试类独立 `jdbc:sqlite:file:<test-name>?mode=memory&cache=shared`，Flyway 在内存库上跑完 V1–V12 | 既验证迁移脚本，又免去清理数据 |
| 规划器替身 | `@MockitoBean CoachPlanner` / `OutlineDraftPlanner` 返回确定性决策 | 把「模型不确定性」与「业务状态机」解耦，测试失败能定位到循环/动作而不是模型心情 |
| 真实约束断言 | 断言 HTTP 状态码（409/422）、视图不变、下载字节、Authorization 头隔离、Key 不回显 | 让安全与幂等不是口头承诺 |
| 小步提交 | 每次提交带明确语义，可独立回滚 | 出问题能二分定位，避免「AI 一次性大改」 |

**不足：**没有 CI 自动跑；没有覆盖率门禁；测试对真实外部依赖（Milvus、Redis、真实模型）覆盖不足；没有逐 change 保存 AI 协作记录。这些已进入 [05](05-production-progress.md) 与 [07](07-open-issues-risks.md) 的改进项。

## 6. 结论

AI 编码与智能体开发显著加快了「把设计语料变成可运行代码与测试」的速度，最有效的用法是：**人定边界与验收、AI 产出实现与边界用例、用假模型与契约测试审查模型行为、用真实实跑结果写文档**。它没有替我们做设计判断——架构取舍（自研循环 vs 框架工具调用、关系表 vs 单聚合）、安全边界与「哪些没验证」的判断全部由人负责。这一点与产品本身的命题一致：**把生成交给模型，把裁决留给可验证的证据。**

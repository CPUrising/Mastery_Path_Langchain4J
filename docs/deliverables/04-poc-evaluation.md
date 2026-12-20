# 04 · PoC 评估

> 对应作业 §3 交付物 4：通过 PoC 评估的设计问题与假设、如何评估、结果及其对最终解决方案的影响。
> 原则：只把**实际执行过的验证**写成结果；没有实测证据的假设明确写「未验证」并转入 [07](07-open-issues-risks.md)。所有证据均可在仓库中复核。

## 1. 评估策略

| 手段 | 做什么 | 能回答的问题 | 不能回答的问题 |
| --- | --- | --- | --- |
| **自动化契约测试（JUnit 5）** | 用 `@SpringBootTest(RANDOM_PORT)` + `TestRestTemplate` 打真实 HTTP 端点；用内嵌 `com.sun.net.httpserver.HttpServer` 伪装 OpenAI 兼容服务；用 `InMemoryChatMemoryStore` 替换 Redis | 状态机、幂等、边界条件、SSE 事件、请求结构（模型看到了什么）、降级语义 | 真实模型的教学/判分质量、真实延迟与费用、跨进程部署 |
| **纯函数单元测试** | 对 `ReviewScheduler`、`CoachPlanner`、`OutlinePlanParser`、`OutlineDraftPlanner` 直接断言 | 规则边界、解析与校验分支、非法输入的拒绝方式 | 模型在真实提示下的输出分布 |
| **代码审查 + 静态核对** | 对照需求/设计逐条检查控制器、服务、迁移脚本、部署文件 | 覆盖范围、缺口、安全边界 | 运行时行为 |
| **（未执行）实模型冒烟** | 启动完整服务 + 真实提供方，跑一遍「建路径→大纲→教练→复习→资料库」 | 端到端体验、生成质量、时延/成本 | ——（列入后续计划） |
| **（未执行）Milvus / Compose 演练** | 真实 Milvus + Embedding 服务上传/检索；`docker compose up --build` | RAG 链路与容器编排 | —— |

## 2. 本轮实测记录

- **时间**：2026-12-20
- **环境**：Windows / PowerShell；JDK 21.0.11（`C:\Program Files\Java\jdk-21.0.11`）；项目自带 Maven Wrapper。
- **命令**：`.\mvnw.cmd test`（仓库根目录）
- **说明**：本机环境变量 `JAVA_HOME` 原先指向一个不存在的目录导致首次启动报错（`JAVA_HOME is set to an invalid directory`），显式设置 `JAVA_HOME` 后运行成功；这属于本机环境问题，不是代码失败。
- **结果**：

| 测试类 | 用例数 | 结果 | 耗时（秒） | 覆盖重点 |
| --- | --- | --- | --- | --- |
| `chat.ChatStreamingTest` | 2 | 通过 | 8.418 | SSE 逐段输出与两轮消息落库；题卡作答写入导师记忆 |
| `coach.CoachApiTest` | 7 | 通过 | 4.233 | 教练暂停/作答/推进/完成；检索/错题/提示；聊天换题工具与幂等；未判分与重试；同义短答模型判分；附件上传/下载/隔离；已掌握点复习 |
| `coach.CoachMistakeReaderTest` | 2 | 通过 | 0.303 | 错题提取只取非正确作答、最新优先 |
| `coach.CoachPlannerTest` | 11 | 通过 | 0.123 | JSON 动作解析（含代码块围栏）、缺字段拒绝、歧义选项标签拒绝 |
| `learning.LearningApiTest` | 4 | 通过 | 1.456 | 路径/模块/知识点/会话创建；Flyway 表存在；SM-2 排期随作答变化；待复习计数 |
| `learning.outline.OutlinePlanParserTest` | 3 | 通过 | 0.010 | 合法围栏 JSON 解析；空模块与未知类型拒绝 |
| `learning.outline.draft.OutlineDraftApiTest` | 1 | 通过 | 1.193 | 澄清→回答→草稿→修改→确认落库全链路 |
| `learning.outline.draft.OutlineDraftPlannerTest` | 5 | 通过 | 0.028 | 澄清/草稿/修改动作解析与非法计划拒绝 |
| `learning.policy.ReviewSchedulerTest` | 10 | 通过 | 0.011 | 1 天/6 天/EF 增长/上限/下限；失败重置并 10 分钟后再测；首次掌握忽略旧练习间隔 |
| `model.ModelSettingsApiTest` | 1 | 通过 | 1.586 | 发现/测试/应用模型；Key 不回显；不向第三方转发 Key；资料库 Embedding 绑定保持 |
| **合计** | **46** | **46 通过 / 0 失败 / 0 错误 / 0 跳过** | 各类耗时合计约 17.4s | —— |

> 耗时是 Surefire 报告的逐类耗时（不含 Spring 上下文启动的墙钟时间）。本次未生成独立的性能数据，不用它推断性能。

## 3. 设计问题 / 假设 → 评估 → 结果 → 影响

| # | 假设 / 待验证问题 | 如何评估 | 证据 | 结果 | 对设计的影响 |
| --- | --- | --- | --- | --- | --- |
| H-01 | **通用 `AgentLoop` 能承载不同业务流程**：通过配置「动作集 + 规划器 + 运行操作」即可驱动教练与大纲草稿，且每次推进满足「等用户输入即停、步数到即停、终态不再推进」 | API 级测试用 Mockito 替换规划器，真实执行 `AgentLoop` 与动作、经真实 SQLite 落库，再断言视图状态与步骤 | `CoachApiTest.coachPausesForAnswerThenFinishes`、`coachCanSearchReviewAndHint`、`CoachApiTest.masteredPointCanStillStartAReviewExercise`；`OutlineDraftApiTest.clarifiesGeneratesRevisesAndConfirmsDraft` | **成立（契约层）**：教练在 `EXPLAIN → CREATE_QUESTION` 后停在 `WAITING_ANSWER`；`FINISH` 后 `COMPLETED`；大纲草稿依次经过 `WAITING_ANSWER → WAITING_REVIEW → COMPLETED` 并写入 2 个知识点 | 保留自研 `AgentLoop`（D-01/D-03）。真实模型给出的动作序列是否合理未在本轮测量，见 H-09 |
| H-02 | **规划器输出可以被严格校验**：模型返回 Markdown 围栏、缺字段、未知动作、选项标签歧义都能被识别或拒绝，而不是带病执行 | 单测用假 `ChatModel` 返回各种响应，断言抛出的错误类型或规范化结果 | `CoachPlannerTest`（11 用例：如 `parsesExplainDecisionWithFences`、`rejectsSearchWithoutQuery`、`rejectsChoiceWithoutEnoughOptions`、`planningAndReplacementRejectAmbiguousChoiceLabels`）；`OutlineDraftPlannerTest`（5 用例）；`OutlinePlanParserTest`（3 用例） | **成立**：非法响应被拒绝；合法响应被规范化 | 决策失败显式进入 `FAILED` 并写 `ERROR` 步骤，不落半成品（D-02 的配套安全语义） |
| H-03 | **混合判分的失败语义可保证进度不被污染**：模型返回无效结果时不写作答、不改掌握度、可重试；刷新/重试不重复记账 | API 测试模拟模型返回 `{"result":"UNKNOWN"}` 与有效 `partial`，比较前后状态、作答记录与知识点掌握度；另测同义短答被判 `correct`；同题重复提交 | `CoachApiTest.openQuestionPersistsFeedbackAndPartialProgressAfterGradeRetry`、`shortQuestionAcceptsEquivalentWordingThroughModelGrading`、`coachChatsBeforeAndAfterGrading...`（重复提交返回首次结果） | **成立**：首次 `UNKNOWN` 返回 422，`CoachRunView` 与运行前完全相等、`review_due_at` 仍为 null、掌握度不变；重试返回 `partial`，掌握度 0.7 → 0.75，历史只出现一条作答 | 保留 `ungraded` 零状态变更与模型判分（D-05/D-14）；选择题规则判分在 `ChoiceGrader` 中实现但本轮未单独建矩阵测试（记为覆盖缺口 C-02） |
| H-04 | **SM-2 排期规则可预测**：未掌握不排期；首次掌握从 1 天起、第二次 6 天、之后 ×EF；EF 下限 1.3、间隔上限 365 天；答错回到 10 分钟后 | 纯函数单元测试 + API 集成测试读 `knowledge_point` 列断言 | `ReviewSchedulerTest`（10 用例：`firstCorrectSchedulesOneDay`、`secondCorrectSchedulesSixDays`、`laterCorrectGrowsIntervalByEaseFactor`、`intervalIsCapped`、`easeFactorNeverDropsBelowFloor`、`incorrectResetsAndSchedulesQuickReview`、`partialCountsAsPassWithLowerEase`、`masteryDeterminesWhetherAnIncorrectAnswerKeepsAReview` 等）；`LearningApiTest.correctAnswerAdvancesReviewSchedule` | **成立**：边界行为与设计一致（例如首次答对到掌握后 `interval=1, repetitions=1, EF=2.6`） | 保留 SM-2 风格排期与「首次/重新掌握才起算」语义（D-06 下游）；参数仍是先验，未用真实复习日志标定 |
| H-05 | **教练会话内可「边问边学」**：未答题时提问不触发判分、不推进步数；模型只看到题干/选项而不看到标准答案；显式换题通过受约束工具完成且幂等 | API 测试捕获发往假模型服务的请求体，断言是否携带 `tools`、题目文本与是否包含标准答案；对换题前后的 run / 消息 / 旧题提交断言 | `CoachApiTest.coachChatsBeforeAndAfterGradingAndReplacesOnlyTheCurrentQuestion` | **成立**：提问请求不带工具、不含标准答案；换题请求带 `replaceQuestion` 工具、不含标准答案与判分请求；换题后旧题提交返回 409，重复聊天不重复换题；换题失败时保留原题 | 保留 `CoachAssistant` + `CoachToolProvider` 的条件挂载与同轮幂等；模型是否会在不该换题时调用工具仍需真实模型观察（H-09） |
| H-06 | **附件可以在不建索引的前提下作为上下文**：图片以 base64、文本以文字进入本轮请求；历史消息只保留原文，不重复携带大附件；原文件可按会话下载且跨会话不可取 | API 测试用 multipart 上传 `.md` 与真实生成的 PNG，断言响应 SSE 事件、假模型请求体内容、历史与下载响应头/字节，以及下一轮请求不再带 base64 | `CoachApiTest.attachmentTurnSendsDocumentAndImageAndRestoresOriginalFilesFromHistory` | **成立**：非法 PNG 返回 400 且不落历史；合法请求包含文档文本与 `data:image/png;base64,`；历史 2 条消息、附件 2 个；按本会话下载返回原字节，跨会话 404；下一轮请求不再含 base64；纯图片消息自动补充解读提示 | 保留附件通道（D-12）与 `storeRetrievedContentInChatMemory(false)`；真实模型的视觉读图质量未验证 |
| H-07 | **SSE 流式 + 记忆 + 导师工具可工作**：逐段文本以 `token` 事件发出、结束后两条消息落库；学习模式题卡作答会把判分事件补进导师记忆 | API 测试真实走 HTTP，假模型输出两个分片；随后模拟题卡提交并再发一轮，检查发往模型的请求包含题卡题干 | `ChatStreamingTest.streamsTokensAndPersistsBothMessages`、`cardAttemptIsVisibleInTutorMemory` | **成立（契约层）**：响应 `text/event-stream` 且含两个 `token` 分片；`chat_message` 恰为 user/assistant 两条；下一轮模型请求包含题干探测串 | 保留 AiServices 流式路径；注意这些测试用 `InMemoryChatMemoryStore`，**真实 Redis 序列化未被测试覆盖**（缺口 C-03） |
| H-08 | **模型配置可自助完成且不破坏既有资料库**：发现模型→保存服务商→测试并应用→运行时立即切换；不把密钥回显或转发给其他地址；已有资料库保持原 Embedding 绑定 | API 测试本地假提供方：校验 `/models` 鉴权头、`/apply` 对不存在模型返回 502 且不改当前模型、切换后 `ChatModel` 输出改变、两库绑定不同 collection 与维度、旧版遗留库被接管 | `ModelSettingsApiTest.discoversTestsAndAppliesModelsWhileKeepingExistingLibraryBindings` | **成立（本地假服务）**：4 个模型被列出；Key 不出现在视图；换模型后 `chat.chat("hello")` 输出 `chat-a → chat-b`；旧库 `indexForRead` 保持原值；遗留库被接管到 `legacy_chunks` | 保留「配置入库 + 测试后应用 + `RuntimeModels` 缓存」（D-09）；真实服务商的 CORS/代理/流式差异未验证 |
| H-09 | **真实模型的教学与生成质量、时延与成本可接受**：模型能稳定按动作协议推进、讲解不泄题、题目与大纲可用 | **未执行**（需要真实提供方与人工评审） | 无 | **未验证** | 不能据此认为端到端体验已达标；列入 [07](07-open-issues-risks.md) 的 OQ-01～OQ-04 与后续实验 |

## 4. 覆盖缺口（已有代码但本轮未被自动化用例覆盖）

| # | 缺口 | 位置 | 风险 | 建议 |
| --- | --- | --- | --- | --- |
| C-01 | 资料库上传 / 检索 / 删除 | `KnowledgeDocumentService`、`MilvusVectorStore`、`LibraryService` | 主链路无回归保护，演示时可能才发现问题 | 用 Testcontainers 或本地 Milvus 写 1 个上传→检索→删除集成测试；演示前手动走一遍 |
| C-02 | 选择题规则判分矩阵 | `ChoiceGrader` | 选项正文匹配（如提交正文 `"2"`）与标签匹配的边界未逐条断言 | 增加参数化单测（标签/正文/大小写空白/无效选项/空答） |
| C-03 | Redis 记忆真实读写 | `RedisChatMemoryStore` | 序列化格式/键/TTL 行为未被测试；测试用内存实现替换 | 用本地 Redis 或 Testcontainers 写 1 个存取断言 |
| C-04 | 普通导师工具体验（`createQuestion` / `gradeAnswer`） | `LearningTools`、`TutorAssistant` | 仅通过 `TutorMemoryNotifier` 间接覆盖，未验证模型调用工具后的消息与题卡 | 用假模型输出 `tool_calls` 跑一次普通会话 |
| C-05 | 大纲一次性生成端点 | `OutlineService`、`OutlineAssistant` | 解析器有单测、草稿有 API 测试，但 `generate` 端点本身没有 API 测试 | 假模型返回固定 JSON，断言模块/知识点落库与 409 冲突 |
| C-06 | 并发写与重复请求竞争 | `CoachService.answer`（模型判分后再开事务、事务内二次校验） | 注释声明的并发语义未被并发测试证明 | 用两线程同时提交/换题或延后模型响应做竞态用例 |

## 5. 结果对设计的影响（结论）

1. **保留**：通用 `AgentLoop`、JSON 动作规划器（教练/草稿）、混合判分与 `ungraded` 零状态变更、SM-2 排期、Redis 记忆窗口、附件「仅本轮注入」、模型配置「测试后应用 + 资料库固定索引」、自研单页前端。
2. **需要补的阶段**（不是推翻设计，而是验证缺口）：真实模型端到端与质量评估（H-09）、RAG 集成验证（H-10）、Compose 演练（H-11）、并发与性能测量（H-12），以及 §4 的 6 个覆盖缺口。
3. **当前对「可演示」的判断**：在本地 JDK + Redis + 已配置的模型服务条件下，核心闭环（建路径 → 大纲草稿/一次性生成 → 教练讲解/出题/判分/复习 → 聊天答疑与附件）具备演示条件；资料库上传展示前必须先在目标环境完成一次真实 Milvus 与 Embedding 模型联调。

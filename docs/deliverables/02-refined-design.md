# 02 · 细化设计（架构 · 关键决策 · 变更日志）

> 对应作业 §3 交付物 2：更新后的逻辑架构、部署架构与技术架构（附图）；关键设计决策及其理由与备选方案；记录自第二部分以来细化的变更日志。
> 阅读基线：`MasteryPath_JAVA/docs/design/`（第二部分）。本文档只描述**当前仓库**的实际设计与实现，并在 §8 给出与基线的差异。

---

## 1. 逻辑架构

### 1.1 系统上下文（C4-L1）

```mermaid
flowchart TB
    learner["学习者<br/>（自学者 / 备考者，单用户）"]
    subgraph mp["MasteryPath 系统边界"]
        sys["MasteryPath<br/>知识地图 + 教练循环 + 复习 + 资料库"]
    end
    llm["OpenAI 兼容模型服务<br/>（对话 / 判分 / 规划 / 大纲生成）"]
    emb["OpenAI 兼容 Embedding 服务<br/>（可与对话服务同源）"]
    files["本地上传资料<br/>Markdown / TXT / 文本型 PDF / 截图"]

    learner -->|"浏览器：建路径、大纲、教练对话、复习、配置模型"| sys
    sys -->|"chat/completions（流式与非流式）"| llm
    sys -->|"embeddings"| emb
    files -->|"资料库上传 / 聊天附件"| sys
    sys -->|"HTML / JSON / SSE / 附件下载"| learner
```

**叙述。** 系统只有一类用户（学习者），同时承担「本地管理员」角色（在页面里配置模型服务商）。所有智能能力都经由**可替换、可在页面配置**的 OpenAI 兼容服务；判定与进度推进不依赖模型。除模型服务外，系统只依赖本地 Redis、SQLite 文件与（可选启用的）Milvus。

### 1.2 容器视图（C4-L2）

```mermaid
flowchart TB
    subgraph browser["浏览器"]
        spa["静态单页应用<br/>index.html + coach-learning.js + landscape.js + model-settings.js"]
    end

    subgraph host["应用主机（单机）"]
        app["Spring Boot 3.5 / JDK 21<br/>:8080 · REST + SSE + 静态资源"]
        subgraph data["文件系统 data/"]
            db[("masterypath.db<br/>SQLite（18 张表）")]
            lsql["（无知识库文件目录：文档元数据入库，向量在 Milvus）"]
        end
        redis[("Redis 7<br/>:6379 · 对话记忆")]
        milvus[("Milvus standalone<br/>:19530 · 向量集合")]
    end

    provider["OpenAI 兼容提供方<br/>对话 / 流式 / Embedding"]
    mock["测试用假模型 HTTP 服务<br/>（JUnit 内嵌，开发/测试期）"]

    spa -->|"REST：路径 / 大纲 / 资料库 / 教练运行 / 设置"| app
    spa -->|"POST SSE：聊天与附件答疑"| app
    app --> db
    app -->|"ChatMemoryStore（JSON + TTL 30 天）"| redis
    app -->|"向量写入与检索（仅资料库使用）"| milvus
    app -->|"chat/completions · embeddings"| provider
    app -.->|"仅测试期"| mock
```

**三个外部依赖的定位：**

- **SQLite 是唯一事实源**：路径、知识点掌握度、作答、会话消息、教练运行与步骤、大纲草稿、模型配置均落库；文件即 `MASTERYPATH_DATA_DIR`（默认 `data/`）下的 `masterypath.db`。
- **Redis 是「上下文」不是「记录」**：保存 LangChain4j 的消息窗口（`MessageWindowChatMemory`，40 条），键 `masterypath:chat:memory:<sessionId>`，TTL 30 天；即使 Redis 清空，历史消息仍在 `chat_message` 表中，只是模型不再记得窗口外的对话。
- **Milvus 是可选强依赖**：`MilvusVectorStore` 懒初始化，未启动 Milvus 时应用仍可启动；只有上传/检索资料时才连接。

### 1.3 组件视图（C4-L3）

```mermaid
flowchart TB
    subgraph web["web（HTTP / SSE 适配）"]
        lc["LearningController"]
        cc["ChatController"]
        coachc["CoachController"]
        odc["OutlineDraftController"]
        libc["LibraryController / KnowledgeDocumentController"]
        msc["ModelSettingsController"]
    end

    subgraph agent["agent（通用智能体内核，与业务无关）"]
        loop["AgentLoop&lt;R, D&gt;"]
        ext["AgentPlanner · AgentContextBuilder<br/>AgentAction · AgentRunOperations · AgentDecision"]
    end

    subgraph coach["coach（学习教练）"]
        cp["CoachPlanner（JSON 规划器）"]
        ccb["CoachContextBuilder"]
        acts["Actions：Explain / Search / ReviewMistakes / Hint / CreateQuestion / Finish"]
        cserv["CoachService · CoachRunStore · CoachViewAssembler"]
        ctools["CoachMistakeReader · CoachMaterialSearch"]
    end

    subgraph chat["chat（对话与附件）"]
        ca["CoachAssistant（AiService · 流式）"]
        ta["TutorAssistant（AiService · 流式）"]
        ctp["CoachToolProvider（replaceQuestion）"]
        aug["ChatAttachmentAugmentor（RetrievalAugmentor）"]
        upl["ChatUploads"]
        notif["TutorMemoryNotifier"]
    end

    subgraph outline["learning.outline（大纲）"]
        os["OutlineService（一次性生成）"]
        op["OutlinePlanParser · OutlineWriter"]
        ods["OutlineDraftService（澄清→草稿→修改→确认）"]
        odp["OutlineDraftPlanner · Draft Actions"]
    end

    subgraph learning["learning（学习域）"]
        ls["LearningService"]
        grade["GraderRegistry<br/>ChoiceGrader · ShortAnswerGrader · OpenGrader · ModelAnswerGrader"]
        pol["MasteryPolicy（掌握度）"]
        sched["ReviewScheduler（SM-2 风格排期）"]
        rag["KnowledgeDocumentService · LibraryService<br/>DocumentTextExtractor"]
        mvs["MilvusVectorStore"]
        tools["LearningTools（createQuestion / gradeAnswer）"]
    end

    subgraph model["model（模型运行时）"]
        ms["ModelSettings（服务商 / 选择 / 资料库绑定）"]
        rm["RuntimeModels（客户端缓存）"]
        omp["OpenAiModelProvider（LangChain4j 构造与探测）"]
    end

    subgraph infra["config"]
        ai["AiConfig（ChatMemoryProvider / AiServices 装配）"]
        rms["RedisChatMemoryStore"]
    end

    lc --> ls
    lc --> os
    lc --> ods
    cc --> ca
    cc --> ta
    cc --> cserv
    cc --> rag
    coachc --> cserv
    odc --> ods
    libc --> rag
    msc --> ms

    cserv --> loop
    cserv --> cp
    cserv --> ccb
    cserv --> acts
    cserv --> ls
    cserv --> ctools
    acts --> ls
    acts --> ctools
    acts --> cp
    cp --> model

    ods --> loop
    ods --> odp
    odp --> op
    ods --> op
    ods --> ls

    ca --> ctp
    ca --> aug
    cc --> upl
    cc --> rms
    cc --> ms
    ta --> tools
    tools --> ls
    lc --> notif
    notif --> rms

    ls --> grade
    ls --> pol
    ls --> sched
    ls --> tools
    rag --> mvs
    rag --> rm
    rm --> omp
    ms --> omp
    ai --> rms
    ai --> rm
    ai --> ca
    ai --> ta
```

**分层与依赖约束（与第二部分一致，实现方式变化）：**

| 规则 | 现状与证据 |
| --- | --- |
| 规则（掌握度 / 排期）是纯函数，零 I/O、零 Spring | `learning/policy/MasteryPolicy.java`、`learning/policy/ReviewScheduler.java` 均为 `final` 类 + 静态方法，`now` 显式传入 |
| 业务编排（事务边界）集中在 `service` / `coach.service` / `rag` | `LearningService`、`CoachService`、`OutlineDraftService`、`KnowledgeDocumentService`；模型调用在写事务之外（`CoachService.answer` 先判分后开事务），避免长事务占锁 |
| HTTP/SSE 只做协议适配 | Controller 仅校验入参、调用服务、把 `ResponseStatusException` 映射为 `{message}` |
| 通用智能体内核不依赖业务 | `agent/` 只含 `AgentLoop` 与四个扩展接口；教练与大纲草稿各自通过 `@Configuration` 装配 |
| 模型接入收敛在 `model/` 与 LangChain4j | 领域层与服务层不出现供应商 SDK 类型；切换提供方只改 `model_provider` / `model_selection` |

**谁能改变事实（关键边界的现行版本）：**

| 组件 | 可以判定「已掌握」吗 | 可以调用模型吗 | 可以写库吗 |
| --- | --- | --- | --- |
| `CoachPlanner` / `OutlineDraftPlanner` / 模型 | 否（只能提议动作与内容） | — | 否 |
| `CoachService` / `agent.Actions` | 否（只执行动作与状态迁移） | 经 Planner 间接调用 | 是（经 Store / Repository） |
| `LearningService` + `policy` | **是（唯一计算掌握度与排期的位置）** | 只通过 `GraderRegistry` 的模型判分器 | 是 |
| `AgentLoop` | 否（只调度规划器与动作） | 否（规划器封装在注入的 Planner 中） | 否（经 `AgentRunOperations`） |
| Controller / 前端 | 否 | 否 | 否（只做输入输出） |

---

## 2. 智能体专项（设计更新）

### 2.1 两类智能体形态

| 形态 | 使用的流程 | 实现 | 为什么 |
| --- | --- | --- | --- |
| **对话式助手（AiService）** | 普通导师聊天、教练会话中的追问/换题 | LangChain4j `AiServices` + 流式 `ChatModel` + `MessageWindowChatMemory` + `ToolProvider` / `@Tool` + `RetrievalAugmentor` | 对话是「一轮消息 → 流式文本（偶尔一次工具调用）」，框架原生支持最省代码，天然兼容多模态与附件 |
| **策略式循环（自研 AgentLoop）** | 学习教练推进、大纲草稿澄清与修改 | 通用 `AgentLoop<R, D>`：规划器每次输出一个 JSON 动作，`AgentAction` 执行并落库步骤，遇到「等待输入/终态/最大步数」暂停或结束 | 流程需要**可恢复状态、可审计步骤、硬预算与确定性动作**；用 LangChain4j 工具调用无法保证「先问再生成」「暂停等输入」「步数上限」这些契约 |

### 2.2 通用 AgentLoop

```mermaid
flowchart TB
    A["advance(run)"] --> B{"状态 = RUNNING？"}
    B -- 否 --> Z["返回（等待输入 / 终态）"]
    B -- 是 --> C{"shouldStop(run)？<br/>（目标达成 / 用户停止 / 连续失败）"}
    C -- 是 --> Z
    C -- 否 --> D{"stepCount ≥ maxSteps？"}
    D -- 是 --> E["complete：已达到最大步数"]
    E --> Z
    D -- 否 --> F["planner.decide(context)"]
    F -->|"异常 / 空决策"| G["fail：决策失败，写入 ERROR 步骤"]
    G --> Z
    F --> H{"action 已注册？"}
    H -- 否 --> G
    H -- 是 --> I["action.execute(run, decision)"]
    I -->|"异常"| G
    I --> J["operations.save(run)"]
    J --> K{"action.blocksForInput()<br/>或终态或非 RUNNING？"}
    K -- 是 --> Z
    K -- 否 --> B
```

### 2.3 学习教练（Coach Loop）

- **状态机**：`RUNNING → WAITING_ANSWER（出题）→ WAITING_REVIEW（判分完成）→ RUNNING（advance 记录观察并续跑）→ COMPLETED / STOPPED / FAILED`。
- **动作集（6 个）**：`EXPLAIN`（讲解）、`SEARCH`（资料检索）、`REVIEW_MISTAKES`（回顾最近 3 道错题）、`HINT`（给不泄题的提示）、`CREATE_QUESTION`（出题并暂停等待作答）、`FINISH`（结束并写总结）。
- **规划器输出**：单条 JSON（`action` + `reason` + 动作参数），由 `CoachPlanner` 解析、去代码块、校验字段并统一大写；无法解析或未知动作视为决策失败（写入 FAILED 终态，不静默继续）。
- **意图与动作的对应**（提示词约定，§2.5 有护栏对照）：先看掌握度与最近作答 → 需要精确资料才 `SEARCH` → 讲过优先出题 → 连续 2 次未答对优先 `REVIEW_MISTAKES` / `HINT` → 复习模式下即使掌握度高也必须作答验证。
- **预算与终止**：`MAX_STEPS = 12`（`CoachService` 创建 run 时写入 `max_steps`）；连续未答对 **3 次**自动 `STOPPED`（建议先复习资料）；目标掌握度 **0.8**；学习模式下掌握度达标即 `COMPLETED`，复习模式必须当轮作答正确才完成。
- **换题的两种入口**：REST `POST /api/coach/runs/{runId}/questions/{questionId}/replace`；或教练会话聊天里显式要求换题，由 `CoachToolProvider` 暴露的 `replaceQuestion` 工具完成。两者都只能替换**当前未作答**题目，且同一轮对话中工具幂等（只执行一次），旧题随即不可再提交（409）。
- **作答幂等**：同一题已存在作答记录时直接返回首次结果，不重复记账、不重复判分。

### 2.4 大纲草稿（Outline Draft Loop）

- **流程**：`start → ASK_CLARIFY（2–4 个澄清问题，WAITING_ANSWER）→ 提交答案 → GENERATE_DRAFT（WAITING_REVIEW）→ 可多次 REVISE_DRAFT → confirm 写入正式模块/知识点 → COMPLETED`；任何阶段可 `stop`。
- **预算**：`MAX_STEPS = 8`；回答合并存入 `outline_draft_run.responses_json`；草稿 JSON 存 `plan_json`；步骤存 `outline_draft_step` 供回看。
- **校验同源**：`OutlineDraftPlanner` 在解析阶段就调用 `OutlinePlanParser` 校验草稿（模块 1–8 个，每模块 1–10 个知识点，类型只能是 `memory / procedure / concept / design`），不合法即决策失败，不写入半成品。
- **一次性生成**：`POST /api/paths/{pathId}/outline/generate` 走 `OutlineService → OutlineAssistant → OutlinePlanParser → OutlineWriter`；路径已有模块时返回 409，避免覆盖。

### 2.5 记忆与上下文

| 层 | 内容 | 载体 | 是否进入模型 |
| --- | --- | --- | --- |
| 学习状态 | 路径目标、当前模块/知识点、掌握度、连续失败、步数、最近步骤、最近 4 次作答、最近 4 条用户反馈 | `coach_step` / `question_attempt` / `chat_message` / `knowledge_point` → `CoachContextBuilder` 渲染文本 | **是**（按需截断：资料/错题 800 字、提示 300 字、其余 160 字） |
| 对话窗口 | 每会话最近 40 条消息 | `MessageWindowChatMemory` + `RedisChatMemoryStore`（JSON，TTL 30 天） | **是**（LangChain4j 自动装配） |
| 附件 | 本轮图片 base64 / 文档文本（≤12,000 字符） | `InvocationParameters` → `ChatAttachmentAugmentor` 注入本轮 `UserMessage` | **仅本轮**（`storeRetrievedContentInChatMemory(false)`，历史保留原文字） |
| 资料检索 | 每库 topK=4 片段，合计 ≤4 条、≤4,000 字符，带 `[资料n] 《标题》` | `KnowledgeDocumentService.contextForSession` → 系统提示 `reference_material` | **是**（会话对应路径绑定的资料库） |
| 答题卡补记 | 学习模式下前端题卡提交后，将判分结论追加为一条用户消息写入导师记忆 | `TutorMemoryNotifier.recordCardAttempt` | **是**（后续导师答疑能接着讲） |
| 持久消息 | 所有 `chat_message` 与 `chat_attachment` | SQLite | 否（历史回看用，独立于记忆窗口） |

### 2.6 护栏（Guardrails）

```mermaid
flowchart LR
    IN["输入<br/>消息 / 附件 / 作答 / 文档"] --> G1["G1 上下文与附件边界<br/>附件仅本轮注入；检索片段限额"]
    G1 --> G2["G2 步骤与预算<br/>AgentLoop 12 步 / 8 步；连续失败 3 次停止"]
    G2 --> G3["G3 结构化解析与校验<br/>JSON 严格解析；大纲数量/类型约束；未知题型 ungraded"]
    G3 --> G4["G4 答案隔离<br/>QuestionCard 投影不含 expectedAnswer / explanation"]
    G4 --> G5["G5 状态与幂等<br/>WAITING_ANSWER 才可作答；重复提交返回首次结果；换题只对未答生效"]
    G5 --> OUT["输出<br/>SSE 事件 / 视图 / 落库"]
    G3 -.->|"无法判分"| U["ungraded：不写 attempt、不改掌握度，允许重试"]
```

| 护栏 | 防什么 | 机制（证据） |
| --- | --- | --- |
| 答案隔离 | 泄题 | `QuestionCardMapper.toCard` 只输出 `id/type/prompt/options/createdAt`；`QuestionHistoryView` 未答题 `attempt` 为 null；答案只在判分后通过 `AttemptResult` / 反馈返回 |
| 判分不猜 | 幻觉判错 | 选择题规则判分；短答精确匹配失败才交给模型；模型返回非 `correct/partial/incorrect`、反馈为空或超长一律 `ungraded`（`ModelAnswerGrader`） |
| 未判分零状态 | 误解污染掌握度 | `LearningService.recordAnswer` 在 `!decision.isGraded()` 时直接返回；教练作答路径在未判分时抛 422 且不迁移状态（`CoachApiTest.openQuestionPersistsFeedbackAndPartialProgressAfterGradeRetry`） |
| 预算硬上限 | 无限循环 / 成本失控 | `CoachService.MAX_STEPS=12`；`OutlineDraftService.MAX_STEPS=8`；`CoachService.MAX_CONSECUTIVE_FAILURES=3`；超步数或目标达成由 `AgentRunOperations` 终止 |
| 状态机守卫 | 乱序作答 / 重复提交 | `CoachService.requireAnswerableRun` 要求 `WAITING_ANSWER` 且题目匹配；`attemptRepository.existsByQuestionId` 时返回既有结果 |
| 换题约束 | 迟到工具调用污染后续题 | `CoachToolProvider` 仅当当前题可替换且无附件时挂载；工具调用与对话写入在同一事务/同一参数缓存内；换题后旧题提交返回 409 |
| 提示不泄题 | 讲解直接说答案 | 提示词约束 `HINT` 只给方向；当前未判分题只给相关概念/提示，保留最后一步与标准答案（`CoachAssistant` 系统提示） |
| 输入校验 | 超大附件 / 伪造图片 | `ChatUploads`：≤3 个文件、合计 ≤10 MB、单图 ≤5 MB、≤1600 万像素、扩展名与魔数一致、文档合计 ≤12,000 字符；`DocumentTextExtractor` 单文件 ≤20 MB、拒绝扫描版 PDF |
| 下载隔离 | 跨会话取附件 | 附件下载按 `attachmentId + sessionId` 查找，且 `Cache-Control: no-store`、`X-Content-Type-Options: nosniff` |

> 与第二部分护栏的差异：G1「事件流不进上下文」因架构改为关系表而变成「持久消息只做回看，模型只读 Redis 窗口 + 构造出的上下文文本」；G4 从「三个 Projector 白名单」收敛为「`QuestionCardMapper` 单一投影 + 历史视图按作答情况决定是否返回 attempt」；不再有「工具静态分类表 fail-closed」，相应风险见 [07](07-open-issues-risks.md)（R-03）。

---

## 3. 部署架构

```mermaid
flowchart LR
    subgraph user["学习者工作站"]
        browser["浏览器<br/>http://localhost:8080"]
    end

    subgraph compose["docker compose 网络"]
        app["app（Spring Boot）<br/>:8080<br/>Dockerfile 多阶段构建<br/>非 root 用户 · -XX:MaxRAMPercentage=75"]
        redis["redis:7-alpine<br/>:6379"]
        etcd["etcd:v3.5.25<br/>（仅资料库）"]
        minio["minio<br/>（仅资料库）"]
        milvus["milvus:v2.6.27 standalone<br/>:19530 / :9091<br/>（仅资料库）"]
        vol[("卷 masterypath-data<br/>/data/masterypath.db")]
    end

    provider["OpenAI 兼容服务<br/>（可通过 host.docker.internal 指向宿主机）"]

    browser -->|"HTTP"| app
    app -->|"SPRING_DATA_REDIS_HOST=redis"| redis
    app -->|"MILVUS_HOST=milvus"| milvus
    app --> vol
    milvus --> etcd
    milvus --> minio
    app -->|"HTTPS（openssl 出站）"| provider
```

| 维度 | 设计（证据） |
| --- | --- |
| 进程模型 | 单一 Spring Boot 进程同时提供 API 与静态页面；无独立前端进程（`src/main/resources/static/`） |
| 配置方式 | `application.yml` 默认 `local` profile：SQLite `jdbc:sqlite:${MASTERYPATH_DATA_DIR:data}/masterypath.db`、Hikari `maximum-pool-size: 1`、JPA `ddl-auto: none`、Flyway 开启、Redis `127.0.0.1:6379`、Milvus `127.0.0.1:19530`；`docker-compose.yml` 传入 `SPRING_PROFILES_ACTIVE=docker`、`SPRING_DATA_REDIS_HOST=redis`、`MILVUS_HOST=app 所用服务名` 与模型环境变量回退 |
| 数据持久化 | 本地：`data/masterypath.db`；容器：`masterypath-data:/data`（Dockerfile `VOLUME ["/data"]`） |
| 启动依赖 | Redis 必须可用（记忆读写）；Milvus 懒连接，未启动时应用可启动但不能上传/检索资料；etcd/minio 仅支撑 Milvus |
| 网络边界 | 默认假设本机访问；容器对宿主暴露 `APP_PORT`（8080）、`REDIS_PORT`、`MILVUS_PORT`；无鉴权（见 [07](07-open-issues-risks.md)） |
| 模型服务连通 | 容器内访问宿主机服务用 `host.docker.internal`（`docker-compose.yml` 已配置 `extra_hosts`），亦可指向外部服务 |

**部署决策。** 选择单机 + SQLite + 外部可插拔模型，而非 Kubernetes/PostgreSQL：目标用户是单个自学者，本地数据与零运维优先（延续第二部分 ADR-11）。第三部分的变化是把「独立 Next.js 容器」换成「后端直出静态资源」，把「手写嵌入」换成「Milvus 外部服务」，使部署从「两进程 + 一个数据目录」变为「一个应用容器 + 按需数据服务」，同时保留了离线/本地运行的 `local` profile。

---

## 4. 技术架构（选型、备选与否决理由）

| 关注点 | 现行选型 | 备选 | 抉择理由 |
| --- | --- | --- | --- |
| 语言/运行时 | Java 21 | Node/TS 全栈、Go | 延续团队技术栈；record / sealed 便于 DTO 与枚举建模 |
| 应用框架 | Spring Boot 3.5.16（web / validation / data-jpa / data-redis / test） | Quarkus、Micronaut | 生态与排错资料充足；与 LangChain4j Spring Boot starter 集成直接 |
| 智能体框架 | **LangChain4j 1.24.1-beta34**（open-ai starter、spring-boot starter、milvus） | 继续手写 HTTP/SSE 适配（第二部分） | 省去 OpenAI 协议、SSE 解析、流式工具调用、多模态消息、RAG 入库与 Milvus 适配的样板；代价是依赖 beta 版本与框架行为需实测（见 07） |
| 对话编排 | AiServices（流式）+ 自研 `AgentLoop` | 全部 LangChain4j Agent / 全部手写 | AiService 适合对话问答与偶发工具；策略式教学循环需要暂停、恢复、步数与步骤审计，自研循环更可控 |
| 持久化 | SQLite（`sqlite-jdbc` 3.54.1.0）+ Spring Data JPA/Hibernate + Hibernate SQLite 方言 + Flyway 12 | 第二部分「单聚合 JSON + CAS」（`LearningStore`）；PostgreSQL | 关系表让查询、删除、按表排查与迁移显式；放弃 CAS 乐观锁后单用户下可接受；多用户需换 PostgreSQL（见 07） |
| 迁移 | Flyway（V1–V12，含一个 Java 迁移重建 `learning_session` 以扩展 `mode` CHECK） | 应用启动时手写 DDL | 版本化、可追溯到文件；SQLite 不能改 CHECK 时用 Java 迁移处理重建 |
| 对话记忆 | LangChain4j `MessageWindowChatMemory(40)` + 自写 `RedisChatMemoryStore` | 仅 SQLite `chat_message`（第二部分）；进程内 Map | 窗口裁剪与 TTL 交给成熟组件；Redis 存储与 JVM 解耦；失败可降级为无记忆 |
| 向量存储与 RAG | **Milvus standalone** + `langchain4j-milvus` + `EmbeddingStoreIngestor`，切块 `recursive(800, 80)`，检索 topK=4 / 4000 字符 | 第二部分「内存暴力点积（JSON 索引）」 | 大规模文档检索不再占 JVM 内存、支持按元数据过滤；代价是引入 etcd/minio/milvus 三个服务（懒连接缓解启动耦合） |
| 模型接入 | `OpenAiChatModel` / `OpenAiStreamingChatModel` / `OpenAiEmbeddingModel`，HTTP 客户端为 `SpringRestClientBuilder`（不跟随重定向） | 第二部分手写 `OpenAiCompatibleClient` + `SseParser` | 功能对等且显著少代码；通过 `RuntimeModels` 在设置变更时缓存重建，不把供应商类型带入领域层 |
| 模型配置存储 | 数据库三表：`model_provider`、`model_selection`、`library_embedding`；`RuntimeModels` 内存缓存 | `settings.json`（第二部分）；仅环境变量 | 页面可读可改、可测试后应用；资料库首次上传即绑定索引配置，后续换模型不破坏旧向量；环境变量保留为未配置时的回退 |
| 判分 | `GraderRegistry`：选择题确定性判分；短答先精确匹配、否则模型判分；开放题模型判分 | 全确定性（第二部分）；全模型 | 选择题零成本零延迟；短答/开放题接受等价表述；`ungraded` 语义防止无效判分污染进度；模型判分结果受 JSON 结构与白名单校验 |
| 掌握度 | 线性规则：正确 +0.2、错误 −0.1、部分 +0.1（上限 0.75），门槛 0.8 | 第二部分：最近 5 次加权窗口 ≥0.9 | 教师/学习者可直接口算解释；教练循环与每步反馈绑定，步数少反馈快；代价是无遗忘曲线与置信度建模（A-04） |
| 复习排期 | SM-2 风格：`quality: correct=5 / partial=3 / incorrect=2`，EF 初值 2.5、下限 1.3，间隔 1 天 → 6 天 → ×EF，失败 10 分钟后重学 | FSRS、固定间隔、第二部分（同算法但绑定不同状态机） | 可手算、可断言；数据积累不足时不上 FSRS |
| 前端 | 原生 HTML + CSS + JS 单页（`index.html` + `coach-learning.js` + `landscape.js` + `model-settings.js`） | 第二部分 Next.js 14 + React | 去掉 Node 构建与第二进程，Docker 镜像与部署更简单；代价是缺少组件化、国际化和路由级代码分割（见 05） |
| 测试 | JUnit 5 + Spring Boot Test + Mockito + 内嵌 `HttpServer` 假 OpenAI 服务 | 真实模型回归、录制回放 | 可离线、可重复断言请求结构与流式事件；测试替换 `ChatMemoryStore` 为 `InMemoryChatMemoryStore` |

---

## 5. 数据模型（ER）

```mermaid
erDiagram
    learning_path {
        TEXT id PK
        TEXT topic
        TEXT goal
        TEXT created_at
        TEXT updated_at
    }
    module {
        TEXT id PK
        TEXT path_id FK
        TEXT title
        INTEGER sort_order
    }
    knowledge_point {
        TEXT id PK
        TEXT module_id FK
        TEXT title
        TEXT type
        REAL mastery
        INTEGER mastered
        TEXT review_due_at
        REAL ease_factor
        INTEGER interval_days
        INTEGER repetitions
    }
    learning_session {
        TEXT id PK
        TEXT path_id FK
        TEXT mode
        TEXT knowledge_point_id FK
        TEXT title
    }
    chat_message {
        INTEGER id PK
        TEXT session_id FK
        TEXT role
        TEXT content
        TEXT created_at
    }
    chat_attachment {
        TEXT id PK
        INTEGER message_id FK
        INTEGER position
        TEXT filename
        TEXT content_type
        BLOB bytes
    }
    question {
        TEXT id PK
        TEXT path_id FK
        TEXT knowledge_point_id FK
        TEXT session_id FK
        TEXT type
        TEXT prompt
        TEXT options_json
        TEXT expected_answer
        TEXT explanation
    }
    question_attempt {
        INTEGER id PK
        TEXT question_id FK
        TEXT answer
        TEXT result
        TEXT grader
        TEXT feedback
        TEXT created_at
    }
    coach_run {
        TEXT id PK
        TEXT path_id FK
        TEXT knowledge_point_id FK
        TEXT session_id FK
        TEXT status
        REAL mastery_start
        REAL mastery_target
        INTEGER step_count
        INTEGER max_steps
        INTEGER consecutive_failures
        TEXT pending_question_id
        TEXT stop_reason
    }
    coach_step {
        INTEGER id PK
        TEXT run_id FK
        INTEGER step_index
        TEXT type
        TEXT title
        TEXT content
        TEXT tone
    }
    outline_draft_run {
        TEXT id PK
        TEXT path_id FK
        TEXT status
        INTEGER step_count
        INTEGER max_steps
        TEXT responses_json
        TEXT pending_questions_json
        TEXT plan_json
        TEXT revision_request
        TEXT stop_reason
    }
    outline_draft_step {
        INTEGER id PK
        TEXT run_id FK
        INTEGER step_index
        TEXT type
        TEXT title
        TEXT content
    }
    knowledge_library {
        TEXT id PK
        TEXT name
        TEXT created_at
    }
    knowledge_document {
        TEXT id PK
        TEXT library_id FK
        TEXT title
        TEXT filename
        TEXT file_type
        TEXT created_at
    }
    learning_path_library {
        TEXT id PK
        TEXT path_id FK
        TEXT library_id FK
    }
    model_provider {
        TEXT id PK
        TEXT name
        TEXT base_url
        TEXT api_key
    }
    model_selection {
        TEXT kind PK
        TEXT provider_id FK
        TEXT model_name
        INTEGER dimension
        TEXT collection_name
    }
    library_embedding {
        TEXT library_id PK
        TEXT provider_id FK
        TEXT model_name
        INTEGER dimension
        TEXT collection_name
    }

    learning_path ||--o{ module : "包含"
    module ||--o{ knowledge_point : "包含"
    learning_path ||--o{ learning_session : "开启"
    learning_session ||--o{ chat_message : "包含"
    chat_message ||--o{ chat_attachment : "携带"
    learning_path ||--o{ question : "归属"
    knowledge_point ||--o{ question : "考查"
    learning_session ||--o{ question : "产生"
    question ||--o{ question_attempt : "作答"
    learning_path ||--o{ coach_run : "教练"
    knowledge_point ||--o{ coach_run : "目标"
    learning_session ||--o{ coach_run : "承载"
    coach_run ||--o{ coach_step : "步骤轨迹"
    learning_path ||--o{ outline_draft_run : "大纲草稿"
    outline_draft_run ||--o{ outline_draft_step : "步骤轨迹"
    knowledge_library ||--o{ knowledge_document : "包含"
    learning_path ||--o{ learning_path_library : "绑定"
    knowledge_library ||--o{ learning_path_library : "被绑定"
    model_provider ||--o{ model_selection : "提供"
    model_provider ||--o{ library_embedding : "索引"
    knowledge_library ||--o| library_embedding : "固定索引配置"
```

**模型说明：**

1. **规范化替代单聚合**：掌握度落在 `knowledge_point.mastery / mastered`，复习状态落在同一行的 `ease_factor / interval_days / repetitions / review_due_at`；教练运行的当前题在 `coach_run.pending_question_id`，运行历史在 `coach_step`。单用户下没有跨行并发写竞争（Hikari 池大小为 1），因此不再需要 `version` CAS。
2. **题目与答案同表但投影隔离**：`question.expected_answer` / `explanation` 存在服务端；发给前端的 `QuestionCard` 由 `QuestionCardMapper` 显式挑字段构造，不序列化实体。
3. **资料库与路径多对多**：`learning_path_library` 是连接表；`knowledge_document` 归属资料库；向量本体在 Milvus，元数据 `libraryId / documentId / documentTitle` 写在向量记录的 metadata 中，删除文档时按 `documentId` 过滤删除。
4. **资料库 Embedding 绑定**：`library_embedding` 在首次上传时写入该库使用的 provider/model/dimension/collection；之后换全局 Embedding 模型不影响旧库检索，新库使用新模型与新 collection（`masterypath_index_<uuid>`）。
5. **历史与审计**：`coach_step`、`outline_draft_step`、`chat_message`、`question_attempt` 只增不删（级联删除除外），用于回看与问题排查。

---

## 6. 关键设计决策与备选

### 6.1 决策一览

| # | 决策 | 优先级 | 一句话立场 | 与第二部分的关系 |
| --- | --- | --- | --- | --- |
| D-01 | 对话用 LangChain4j AiServices，策略循环用自研 `AgentLoop` | ★★★ | 框架负责「说话」，自研内核负责「何时停、停在哪」 | 替换 ADR-13（手写 LLM 适配）；保留 ADR-14（预算）思想 |
| D-02 | 关系表 + Flyway 替代单聚合 JSON + CAS | ★★★ | 单用户下用显式结构换查询与演进清晰度 | 否决 ADR-02 |
| D-03 | 教练循环采用「JSON 动作」而非原生工具调用 | ★★★ | 动作必须落库、可暂停、可数步 | 替换 ADR-09/ADR-14 的实现方式 |
| D-04 | 答案隔离收敛为 `QuestionCardMapper` 单投影 | ★★★ | 答案只在判分后随反馈返回 | 简化 ADR-06 |
| D-05 | 判分混合：确定性选择题 + 精确匹配短答 + 模型判分 | ★★★ | 规则优先，模型兜底，失败即 `ungraded` | 修订 ADR-05（原全确定性） |
| D-06 | 掌握度线性规则（0.8 门槛，+0.2/−0.1/部分≤0.75） | ★★★ | 可解释、可伴随每步反馈立即变化 | 修订 ADR-04 |
| D-07 | Redis 记忆窗口 40 条 + SQLite 全量消息 | ★★ | 记忆是上下文，消息是记录 | 新增 |
| D-08 | Milvus + LangChain4j 入库器；资料库绑定索引配置，懒连接 | ★★ | 规模检索与模型可切换兼得 | 替换第二部分的 JSON 索引 |
| D-09 | 模型配置入库 + 测试后应用 + 运行时缓存 | ★★ | 页面自助配置，不需要重启 | 替换 `settings.json` |
| D-10 | 教练运行显式状态机 + 幂等作答 + 换题约束 | ★★ | 每次推进都有前置条件 | 细化 ADR-09 |
| D-11 | 单页静态前端由后端直出 | ★★ | 少一个进程与构建链 | 替换 Next.js |
| D-12 | 附件作为本轮多模态内容注入，持久化保存原文件 | ★★ | 截图答疑不污染资料库索引 | 新增 |
| D-13 | 大纲两条路径：一次性生成 + 对话式草稿 | ★★ | 简单场景快，复杂场景可澄清与修改 | 新增 |
| D-14 | 未判分/模型异常零状态变更 | ★★★ | 不确定时不记账 | 延续 ADR-05 的不变量 |
| D-15 | Docker Compose 编排 + 可选 Milvus | ★ | 一条命令起完整栈，仅聊天可只起 app+redis | 替代第二部分的「留接缝不提供编排」 |

### 6.2 重点决策展开

#### D-01 框架与自研的边界

- **背景**：第二部分用 `java.net.http.HttpClient` 自写 OpenAI 兼容流式适配（`SseParser`、`tool_calls` 拼装）。第三部分要支持多模态附件、流式对话、工具调用与 RAG，继续手写成本高。
- **决策**：对话场景（`TutorAssistant`、`CoachAssistant`）使用 LangChain4j `AiServices` 流式接口；教学推进类场景（教练循环、大纲草稿）使用自研 `AgentLoop`，规划器只依赖 `ChatModel`。
- **备选与否决**：
  | 备选 | 否决理由 |
  | --- | --- |
  | 全部继续手写 | SSE 解析、多模态消息结构、工具调用状态机需要自行维护，且容易与提供方差异耦合 |
  | 全部用 LangChain4j Agent/工具调用 | 框架工具循环默认「模型决定调用直到停止」，不提供「暂停等用户输入并持久化状态」「最多 12 步」「每步落库」等业务契约；且大纲草稿需要首轮先问再生成，纯工具调用不可保证 |
  | 全部自研 | 重复造流式与多模态轮子 |
- **后果**：正面：对话开发量锐减，附件/RAG/记忆直接用成熟组件；策略循环保持完全可测。负面：同时存在两套智能体心智模型；框架 beta 版本升级需回归（R-01）。

#### D-02 规范化存储替代单聚合 CAS

- **背景**：第二部分的「单聚合 JSON + version CAS」保证状态与事件同版本，但实现上所有数据揉在一块 JSON 中；第三部分要新增资料库、多模型配置、附件、教练运行等，JSON 聚合会持续膨胀。
- **决策**：为路径、知识点、会话、消息、题目、作答、资料库、教练、草稿、设置分别建表；Flyway 管理 schema；JPA 读写。
- **备选与否决**：继续单聚合（查询需反序列化、新增模块侵入聚合结构）；PostgreSQL（单用户无收益，且本地零安装是产品承诺）；事件溯源（复杂度不匹配）。
- **后果**：正面：查询与删除清晰，表结构自解释，迁移可追溯；负面：失去 CAS 的乐观并发控制，依赖 Hikari 单连接串行写入（`maximum-pool-size: 1`）与事务保证；多用户/多实例前必须升级数据库与并发策略（R-04）。

#### D-03 教练循环使用 JSON 动作而非原生工具调用

- **背景**：教练需要在「出题后暂停等待作答」「达到掌握度后停止」「每步记录可回看」上有硬保证；原生工具调用由模型自行决定何时继续。
- **决策**：`CoachPlanner` 每次只输出一个动作 JSON（6 选 1），`AgentLoop` 执行动作并持久化 `coach_step`；`CREATE_QUESTION` 与 `FINISH` 声明 `blocksForInput=true` 使循环暂停/终止；`CoachService` 负责在 `advance` 时观察上一次作答并决策是否完成。
- **备选与否决**：
  | 备选 | 否决理由 |
  | --- | --- |
  | 让模型一次输出多步计划 | 中途插入了学习者作答，后续步骤会基于过期信息 |
  | 原生工具调用（AiService） | 无法保证暂停、步骤计数与动作白名单；工具调用失败难以「毒化」控制 |
  | 仅靠提示词控制步数 | 不可断言 |
- **后果**：正面：动作、步数、状态迁移可单测（`CoachPlannerTest`、`CoachApiTest`），决策失败显式 `FAILED`；负面：依赖模型输出 JSON 的稳定性，解析失败即整轮失败，且每步一次模型调用带来延迟（见 04 评估与 07 风险）。

#### D-05 判分策略的修订

- **背景**：第二部分为「判分零模型调用」，但纯相似度/关键词匹配在同义表述（「可扩容的数组」vs「动态数组」）上误判率高。
- **决策**：`GraderRegistry` 按题型分派：`choice` 确定性比对标签或选项正文（归一化去空白小写）；`short` 先做首尾去空白的精确匹配，失败交给 `ModelAnswerGrader`；`open` 全部走模型判分；模型判分输入是 JSON（`type/question/rubric/answer`），输出必须为白名单结果（`correct/partial/incorrect`）+ 非空 ≤1200 字反馈，否则 `ungraded`。
- **备选与否决**：全确定性（误判同义表达，记录为第二部分 R-11）；全模型（选择题也判错不可复现、成本高）；带提示的规则评分（仍无法理解语义等价）。
- **后果**：正面：同义表述被接受，且失败时 `ungraded` 零状态变更；负面：短答/开放题判分引入模型延迟与成本，`CoachService.answer` 在模型返回后才开启写事务，期间通过事务内二次校验状态防止并发覆盖；判分一致性需标定（A-03）。

#### D-06 掌握度规则的修订

- **背景**：第二部分的「近期加权 0.9 + 证据窗口」适合离线判定的精确性，但教练式逐步练习每次反馈都应体现变化，0.9 阈值对小步反馈过于陡峭。
- **决策**：`MasteryPolicy`：`correct` +0.2（≤1.0）、`partial` +0.1 且不超过 0.75、`incorrect` −0.1（≥0）；`next ≥ 0.8` 即 mastered；结果保留 6 位小数避免浮点抖动。
- **备选与否决**：直接套用第二部分的 0.9 加权窗口（需要多次作答才变化，教练每轮观察无感）；全由模型给掌握度（不可复现，见第二部分 ADR-01）；按知识点类型分档（复杂度超出本期）。
- **后果**：正面：一次答对 +0.2，四次连续答对到 0.8 通过；`partial` 永远达不到门槛，保证部分正确不能通关；复习失败的 `incorrect` 会降低掌握度并重新进入学习状态。负面：不区分题目难度与遗忘曲线，简单题与难题等权；阈值是未标定先验（A-04）。

#### D-07 / D-08 记忆与资料检索

- **决策**：记忆窗口 40 条（`AiConfig`）存 Redis，TTL 30 天；检索按路径绑定资料库、按 `LibraryIndex` 分组查询 Milvus，各集合内按名次交错取前 4 段，防止不同 Embedding 模型分数不可比导致单一模型垄断。
- **备选与否决**：SQLite 全量历史直接喂模型（无界、成本随对话增长）；进程内内存（重启丢失、多实例不共享）；全局单一 Embedding 配置（换模型后旧库向量不可查）；索引文件落本地（规模与过滤能力受限）。
- **后果**：正面：记忆有界、可清、可降级；资料库换模型不影响旧库。负面：Redis 成为必需依赖；窗口截断会丢失早期对话细节（A-06）。

#### D-10 状态机与幂等

- **决策**：`CoachStatus`：`RUNNING / WAITING_ANSWER / WAITING_REVIEW / COMPLETED / STOPPED / FAILED`；`WAITING_ANSWER` 时才能作答；重复提交返回首次结果；`WAITING_REVIEW` 的 `advance` 读取最近一次作答记录并产生 `OBSERVATION` 步骤；同一知识点仅复用进行中的 run（`findActive`）；换题只在当前题未作答且步数未耗尽时允许。
- **备选与否决**：允许历史题补答（会改变已推进的掌握度）；每次作答都推进循环（判分未完成时状态不一致）；允许多个并行 run（同一知识点输出冲突）。
- **后果**：正面：前端可以按状态渲染，任何乱序请求都得到 409/422 明确错误；负面：一个知识点同一时刻只能有一段进行中的教练会话，用户切走再回来会复用旧 run（需要 stop 才能重开新目标）。

#### D-11 静态前端

- **决策**：`src/main/resources/static/index.html` 为单页应用，`coach-learning.js` 负责路径/会话/教练/资料库交互，`landscape.js` 绘制学习空间背景，`model-settings.js` 管理模型设置对话框。
- **备选与否决**：保留 Next.js（需要 Node 进程与构建，单用户产品收益低）；引入前端框架（增加构建链与依赖）。
- **后果**：正面：部署简单、同源无 CORS、一套镜像即可演示；负面：无路由与组件化、无 i18n、样式集中在一个大 CSS，移动端适配有限（见 05）。

#### D-12 附件通道

- **决策**：`POST /api/chat/sessions/{sessionId}/turns` 支持 multipart；`ChatUploads.prepare` 校验并产出 `ChatAttachment`（存 SQLite BLOB）与 LangChain4j `Content` 列表（图片 base64/文本）；`ChatAttachmentAugmentor` 通过 `InvocationParameters` 只把附件加到**当前请求**的 `UserMessage`；SSE `attachments` 事件告知前端新附件，历史接口返回附件元数据，下载走带 `sessionId` 校验的接口。
- **备选与否决**：把附件自动索引进资料库（会污染 RAG 语料且索引成本高）；仅接受纯文本粘贴（无法截图答疑）。
- **后果**：正面：截图答疑与文档解读即发即用，原文件可回看下载；负面：图片占数据库体积，大文件与扫描 PDF 不支持；教练会话中带附件时不会向模型暴露换题工具（`CoachToolProvider` 检查 `ATTACHMENTS`）。

#### D-13 大纲两条路径

- **决策**：`outline/generate` 提供一步到位的大纲；`outline/draft` 提供先澄清（2–4 问）、再生成草稿、可多轮修改、最后确认落库的会话式流程。两者共用 `OutlinePlanParser` 与 `OutlineWriter`。
- **备选与否决**：只保留草稿会话（简单目标也要多点几次）；只保留一次生成（无法吸收学习者基础/时间约束）。
- **后果**：正面：兼顾快与可控；负面：两套提示词与两套入口增加维护面，前端同时展示两个按钮（生成大纲 / 与 AI 讨论大纲）。

#### D-14 未判分与失败处理

- **决策**：判分器只能返回 `correct / partial / incorrect / ungraded`；`ungraded` 不写 `question_attempt`、不改知识点；模型调用失败在 `ModelAnswerGrader` 内吞掉并转为 `ungraded` 提示重试；教练规划失败由 `AgentLoop` 捕获并把 run 置为 `FAILED` 写 `ERROR` 步骤；SSE 流式失败发送 `error` 事件后关闭。
- **后果**：正面：用户随时可重试，不会因为模型抖动扣分或丢题；负面：错误路径主要依赖前端提示，部分异常（如 Redis 不可用）会直接导致请求失败而不是降级（见 07）。

### 6.3 被否决方案总表（答辩速查）

| 备选方案 | 一句话否决理由 | 对应 |
| --- | --- | --- |
| 全部继续手写 LLM 适配 | 重复实现流式/多模态/工具/向量接入，且绑定提供方细节 | D-01 |
| 教练循环全部改用原生工具调用 | 无法保证暂停等作答、步数上限与步骤落库 | D-03 |
| 保留单聚合 JSON + CAS | 资料库/设置/教练轨迹加入后聚合结构膨胀，查询与迁移困难 | D-02 |
| 全部判分继续纯规则 | 同义表述被误判，直接推高或压低掌握度 | D-05 |
| 掌握度继续用 0.9 加权窗口 | 小步教练反馈不敏感，学习者难以感知进步 | D-06 |
| 模型自我评估掌握度 | 不可复现，违背核心命题 | D-06 |
| 记忆直接读 SQLite 全量消息 | 窗口无界、成本线性增长、无 TTL | D-07 |
| 全局单一 Embedding 模型 | 换模型后历史向量失配，需全量重建 | D-08 |
| 附件自动进资料库索引 | 污染 RAG 语料、上传延迟高 | D-12 |
| 保留独立 Next.js 前端 | 多一个进程与构建链，单用户无收益 | D-11 |
| 迁 PostgreSQL / 多用户账号 | 超出本期产品边界，引入运维与合规 | 07 / 05 |
| 直接用 FSRS 排期 | 缺乏复习日志训练参数 | 延续 ADR-07 |

---

## 7. 质量属性场景（更新）

| # | 属性 | 场景（刺激 → 响应） | 设计如何保证 | 验证方式 / 现状 |
| --- | --- | --- | --- | --- |
| QA-1 | 正确性（规则可复现） | 给定当前掌握度与判分结果，重复计算结果一致 | `MasteryPolicy` / `ReviewScheduler` 纯静态函数 + 6 位舍入 | `ReviewSchedulerTest`（10 用例）、`LearningApiTest` 逐值断言 |
| QA-2 | 状态一致性 | 教练在 `WAITING_ANSWER` 收到错误题目 ID 或重复提交 | `requireAnswerableRun` 校验状态与 pending 题；已存在 attempt 直接返回既有结果 | `CoachApiTest` 断言 409 与幂等 |
| QA-3 | 防泄题 | 前端获取题卡与历史 | `QuestionCardMapper.toCard` 不含答案/解析；只有判分后 `AttemptResult` 返回反馈 | 代码审查 + 契约用例（`CoachApiTest` 断言聊天响应不含标准答案） |
| QA-4 | 判分健壮性 | 模型返回非法 JSON / 未知结果 / 空反馈 | `ModelAnswerGrader` 降级 `ungraded`；未判分不落库，返回 422 可重试 | `CoachApiTest.openQuestionPersistsFeedbackAndPartialProgressAfterGradeRetry` |
| QA-5 | 预算与成本 | 模型反复给出非阻塞动作 | 教练 12 步、草稿 8 步上限；达到步数即 `COMPLETED` 并写原因；连续 3 次错自动停 | `CoachApiTest`、`OutlineDraftApiTest` + 代码审查 |
| QA-6 | 可用性（外部依赖缺失） | Milvus 未启动 / Redis 未启动 | Milvus 懒连接、检索失败返回空；Redis 为必需（记忆读写会失败） | 代码审查；**Redis 降级未实现（OQ-03）** |
| QA-7 | 流式体验 | 普通聊天/教练聊天返回多段文本 | `SseEmitter` + LangChain4j `TokenStream`：`token` 逐段、`done` 收尾；异常发 `error` | `ChatStreamingTest`、`CoachApiTest` |
| QA-8 | 附件安全 | 伪造扩展名、超大文件、跨会话下载 | 魔数校验、大小/像素/字符限额；下载按 sessionId 过滤；`no-store` + `nosniff` | `ChatUploads` 代码 + `CoachApiTest` 覆盖 |
| QA-9 | 可演进性 | 页面切换模型或新增提供方 | 配置在库中、`RuntimeModels` 按 target 缓存失效；领域层不依赖供应商类型 | `ModelSettingsApiTest`、代码审查 |
| QA-10 | 数据可迁移 | 备份/迁移本地实例 | 单文件 SQLite + 配置在同库；向量需同迁 Milvus 卷/集合 | 运维说明（见 03 / 05），**未做自动化校验** |

---

## 8. 自第二部分以来的变更日志

> 基线：`MasteryPath_JAVA/docs/design/`（第二部分 ADR-01…15、RR-01…10）。下表记录细化与实现阶段发生的变化；`CHG-*` 为设计变更，`KEEP-*` 为保持不变的核心约束。

| # | 变更 | 原因 | 影响面 | 证据 |
| --- | --- | --- | --- | --- |
| CHG-01 | LLM 接入从手写 HTTP/SSE 适配改为 LangChain4j（OpenAI starter）；对话与教练聊天用 AiServices | 需要流式、多模态、工具调用、RAG 入库等能力，手写维护成本高 | `model/`、`chat/`、`config/AiConfig` | `pom.xml`（`langchain4j-open-ai-spring-boot-starter` 等）、`model/OpenAiModelProvider.java`、`chat/TutorAssistant.java`、`chat/CoachAssistant.java` |
| CHG-02 | 通用可插拔 `AgentLoop<R,D>` + 动作/规划器/运行操作；教练与大纲草稿复用 | 第二部分有多个「回合制」智能体，逐个实现循环重复且难以统一预算与测试 | `agent/`、`coach/`、`learning/outline/draft/` | `agent/AgentLoop.java`、`coach/config/CoachLoopConfig.java`、`learning/outline/draft/config/OutlineDraftLoopConfig.java` |
| CHG-03 | 存储由单聚合 JSON + CAS 改为 18 张关系表 + JPA + Flyway | 新功能（资料库、模型设置、教练轨迹、附件）加入后聚合膨胀；关系查询与迁移更清晰 | `learning/entity`、`learning/repository`、`coach/domain`、`model/ModelSettingsStore`、`src/main/resources/db/migration/*` | Flyway V1–V12（含 `V8__SessionCoachMode.java`）、`application.yml`（`ddl-auto: none`、`maximum-pool-size: 1`） |
| CHG-04 | 对话记忆从 SQLite 消息表改为 Redis 窗口（40 条 / TTL 30 天），SQLite 保留全量历史 | 控制上下文长度与成本，重启/多实例共享 | `config/AiConfig`、`config/RedisChatMemoryStore`、`chat/ChatController` | `src/main/java/com/masterypath/config/RedisChatMemoryStore.java` |
| CHG-05 | 向量检索从内存点积改为 Milvus；切块/写入用 `EmbeddingStoreIngestor`；删除 `knowledge_chunk` 表 | 文档规模增长后内存检索吃紧；交由成熟向量库 | `learning/rag/*`、`MilvusVectorStore`、`V4__drop_knowledge_chunk.sql`、`V5__knowledge_library.sql` | `KnowledgeDocumentService.upload`、`MilvusVectorStore.search` |
| CHG-06 | 资料库独立成实体并与路径多对多；资料库首次索引绑定 Embedding 配置（provider/model/dim/collection） | 同一路径可信赖多个资料库；换全局 Embedding 不能让旧库失效 | `LibraryService`、`ModelSettings.indexForUpload / libraryIndex`、`library_embedding` | `V5__knowledge_library.sql`、`V10__model_settings.sql`、`ModelSettings.java` |
| CHG-07 | 模型配置从 `settings.json`/环境变量改为库表 + 页面配置，提供模型发现、测试并应用；环境变量降级为兼容回退 | 用户希望不重启自助换模型，并验证连通性；容器场景更友好 | `model/ModelSettings*`、`RuntimeModels`、`OpenAiModelProvider`、静态设置对话框 | `ModelSettingsController`、`ModelSettingsStore`、`ModelSettingsApiTest` |
| CHG-08 | 合同/意图分层：教练用「JSON 动作」规划（6 动作），而非工具调用；`CoachToolProvider` 只暴露 `replaceQuestion` | 需要暂停等作答、步数与步骤审计；聊天中的换题需单独约束 | `coach/planning/CoachPlanner`、`coach/action/*`、`chat/CoachToolProvider` | `CoachService`、`CoachPlanner`、`CoachApiTest` |
| CHG-09 | 判分修订：选择题确定性；短答先精确后模型；开放题模型；`ungraded` 零状态变更 | 同义表达无法靠规则覆盖；同时保留选择题零成本与失败不扣分 | `learning/grading/*`、`LearningService.recordAnswer`、`CoachService.answer` | `GraderRegistry`、`ModelAnswerGrader`、`CoachApiTest` 多条用例 |
| CHG-10 | 掌握度由「最近 5 次加权 ≥0.9」改为线性「+0.2 / −0.1 / 部分 ≤0.75，门槛 0.8」 | 教练逐步反馈需要即时、可解释的进度变化 | `learning/policy/MasteryPolicy`、`KnowledgePoint.mastery` | `MasteryPolicy.java`、`LearningApiTest.correctAnswerAdvancesReviewSchedule` |
| CHG-11 | 复习排期保持 SM-2 思想但重新映射质量分（5/3/2）与失败重学 10 分钟；首次掌握/重新达标才起算 | 与新的三值判分对齐；避免未掌握的点产生排期 | `learning/policy/ReviewScheduler`、`LearningService.recordAnswer` | `ReviewScheduler.java`、`ReviewSchedulerTest` |
| CHG-12 | 新增大纲草稿会话（澄清→草稿→修改→确认），保留一次性生成入口 | 第二部分只有一次性生成；需要吸收学习者基础/时间/偏好并可修改 | `learning/outline/draft/*`、`OutlineDraftController`、前端路径页 | `OutlineDraftService`、`OutlineDraftPlanner`、`OutlineDraftApiTest` |
| CHG-13 | 前端由 Next.js 独立进程改为后端直出的单页静态应用 | 单用户本地部署希望一个进程、一条命令；减少构建链 | `src/main/resources/static/*`、`Dockerfile`、`docker-compose.yml` | `index.html`、`coach-learning.js`、`README.md` |
| CHG-14 | 新增聊天附件（图片/文本/PDF）与 SSE 事件 `attachments`，附件随消息持久化并可按会话下载 | 支持截图答疑、资料片段随问随用 | `chat/ChatUploads`、`ChatAttachmentAugmentor`、`chat_attachment` 表、`ChatController` | `V12__chat_attachments.sql`、`ChatUploads.java`、`CoachApiTest.attachmentTurnSendsDocumentAndImage...` |
| CHG-15 | 部署从「无编排文件」补齐为 Dockerfile + Docker Compose（app、redis、可选 etcd/minio/milvus），`local`/`docker` 双 profile | 让评审与交付可一条命令运行；本地运行仍保留 JDK + Redis 路径 | `Dockerfile`、`docker-compose.yml`、`application.yml`、`README.md` | `docker-compose.yml` 服务定义与 `README.md` 快速开始 |
| CHG-16 | 取消第二部分若干设计件的「生产级」承诺（无鉴权、无多用户、无事件表、无 CAS）并显式登记为风险 | 第三部分聚焦可运行原型与关键假设验证；范围收敛 | 设计边界与风险登记 | 本文件；[05](05-production-progress.md)、[07](07-open-issues-risks.md) |
| KEEP-01 | 「模型提议、规则/状态裁决」核心命题 | 产品差异化 | 全系统 | `MasteryPolicy`、`CoachService`、`GraderRegistry` |
| KEEP-02 | 答案只存服务端、不随题卡下发 | 防泄题 | `QuestionCardMapper` | `QuestionCardMapper.java` |
| KEEP-03 | 出题即暂停回合、作答与判分原子化（先判分后推进） | 保证「提问-作答-反馈」是一个单位 | `CreateQuestionAction.blocksForInput`、`CoachService.answer` | `CreateQuestionAction.java`、`CoachService.java` |
| KEEP-04 | 间隔复习 SM-2 路线（不迁 FSRS） | 无历史日志可拟合 | `ReviewScheduler` | `ReviewScheduler.java` |
| KEEP-05 | 单用户、本地优先、外部仅模型依赖（资料库另需 Milvus） | 产品定位 | 部署与配置 | `application.yml`、`docker-compose.yml`、`README.md` |

---

## 9. 变更 → 实现 / 验证追踪

| 变更 | 主要实现 | 主要测试 / 验证入口 |
| --- | --- | --- |
| CHG-01 / CHG-02 | `agent/AgentLoop`、`coach/config/CoachLoopConfig`、`config/AiConfig` | `CoachApiTest`、`ChatStreamingTest`、`CoachPlannerTest` |
| CHG-03 | `db/migration/V1–V12`、实体与 Repository | `LearningApiTest.flywayCreatesTheCoreTables`、各 API 测试 |
| CHG-04 | `RedisChatMemoryStore`、`AiConfig.chatMemoryProvider` | `ChatStreamingTest`（替换为 `InMemoryChatMemoryStore`）、`TutorMemoryNotifier` 路径 |
| CHG-05 / CHG-06 | `KnowledgeDocumentService`、`MilvusVectorStore`、`LibraryService` | 代码审查；**缺可离线运行的 Milvus 集成测试（见 04 / 07）** |
| CHG-07 | `ModelSettings`、`ModelSettingsController`、`OpenAiModelProvider` | `ModelSettingsApiTest`（1 用例） |
| CHG-08 | `CoachPlanner`、`coach/action/*`、`CoachService` | `CoachPlannerTest`（11 用例）、`CoachApiTest`（8 用例）、`CoachMistakeReaderTest`（2 用例） |
| CHG-09 | `learning/grading/*` | `CoachApiTest`（模型判分、未判分与重试）；**无独立的判分矩阵单测（见 04）** |
| CHG-10 / CHG-11 | `MasteryPolicy`、`ReviewScheduler` | `ReviewSchedulerTest`（10 用例）、`LearningApiTest` |
| CHG-12 | `OutlinePlanParser`、`OutlineService`、`OutlineDraftService`、`OutlineDraftPlanner` | `OutlinePlanParserTest`（3 用例）、`OutlineDraftPlannerTest`（5 用例）、`OutlineDraftApiTest`（1 用例） |
| CHG-13 | `static/index.html`、`coach-learning.js`、`workspace.css` | `CoachApiTest` 检查首页与脚本可访问 |
| CHG-14 | `ChatUploads`、`ChatAttachmentAugmentor`、`ChatController` | `CoachApiTest.attachmentTurnSendsDocumentAndImageAndRestoresOriginalFilesFromHistory` |
| CHG-15 | `Dockerfile`、`docker-compose.yml`、`README.md` | 未见自动化验证；以 `README.md` 步骤为准（待补一次干净环境演练） |

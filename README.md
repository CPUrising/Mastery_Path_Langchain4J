# MasteryPath

> 掌握式学习系统：AI 生成知识地图 → 逐点学习 → 出题判分 → 掌握度与复习排期。

MasteryPath 是一个基于 **Spring Boot + LangChain4j** 的学习系统。它不是一次性的问答工具，而是把学习目标拆成模块和可检验的知识点，用 AI 导师对话、题卡判分和掌握度模型驱动完整的学习闭环。

## 功能

- **AI 知识地图**：先通过澄清问题卡了解基础与偏好，生成草稿后支持对话式修改，确认后再写入模块和可检验知识点。
- **掌握式学习**：每个知识点维护掌握度，达到 0.8 视为掌握。简答题和开放题支持模型判分与作答反馈。
- **复习排期**：掌握后开始间隔复习，从侧栏或首页进入「待复习」即可查看到期的知识点。
- **AI 学习教练**：每个知识点有一个入口，结合讲解、出题、资料检索、错题回顾和随时可用的流式对话。支持选择题、简答题和开放题，判分后更新掌握度。
- **资料库 RAG**：上传 Markdown / TXT / 文本型 PDF，切块、向量化写入 Milvus；对话时按关联资料库检索并注入引用。
- **静态前端**：由应用直接提供 HTML、CSS 和 JavaScript。

## AI 学习教练（Phase 2）

单个知识点的教练循环：

```
观察状态 → 模型决策 → 执行动作 → 记录轨迹 → 暂停 / 继续 → 结束
```

- **目标**：把当前知识点掌握度练到 ≥ 0.8。
- **动作**：讲解（EXPLAIN）、出题（CREATE_QUESTION）、检索资料（SEARCH）、回顾错题（REVIEW_MISTAKES）、提示（HINT）、结束（FINISH）。
- **资料检索**：`SEARCH` 复用现有 RAG，按路径关联的资料库检索，结果写入时间线，供下一轮讲解或出题引用。
- **错题回顾**：`REVIEW_MISTAKES` 取最近非 correct 的作答，帮助模型针对错因讲解。
- **渐进提示**：`HINT` 只给方向，不直接泄露答案。
- **暂停恢复**：出题后进入 `WAITING_ANSWER`，交卷并判分后进入 `WAITING_REVIEW`。点击「继续练习」才把作答结果交给下一轮决策。
- **随时提问**：开始练习前、等待作答、判分后和练习结束后都可提问。教练能结合当前题目和最近一次判分讲解。
- **按意见换题**：作答前可以直接发送「这道题太抽象，换一道有具体数字的题」。教练调用 `replaceQuestion` 工具后，新题会显示在对话下方，原题作废且不计分。也可以点「换一道题」。两种方式共用同一条出题流程。
- **硬限制**：最多 12 步、连续 3 次未答对停止、达到掌握目标自动结束。
- **可观测**：每次运行和每一步都落库（`coach_run` / `coach_step`），前端以时间线展示。
- **会话**：教练流程、题卡和对话共用一个 `coach` session。同一知识点再次打开时恢复上次运行。

当前是 Phase 2：单知识点、非 token 级流式讲解、未接入难度分级和多 Agent；已支持资料检索、错题回顾和渐进提示。

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 21, Spring Boot 3.5.16 |
| AI | LangChain4j 1.24.1-beta34, OpenAI-compatible Chat / Embedding |
| 持久化 | SQLite + Spring Data JPA + Flyway |
| 会话记忆 | Redis（LangChain4j `ChatMemoryStore`） |
| 向量检索 | Milvus（`langchain4j-milvus`） |
| 文档解析 | Apache PDFBox 3 |
| 前端 | 原生 HTML / CSS / JS + KaTeX |

## 架构

```
Browser（单文件 SPA）
   │ REST + SSE
Spring Boot
   ├─ Learning domain：paths / modules / knowledge points / sessions / questions
   ├─ AI services：TutorAssistant（流式对话）、OutlineAssistant（JSON 知识地图）
   ├─ AgentLoop：可插拔 Action / Planner / 上下文构造 / 生命周期操作
   ├─ Coach：CoachService（run / step 状态机）、CoachPlanner（六种动作决策）、CoachMaterialSearch（RAG）
   ├─ Tools：createQuestion、gradeAnswer
   ├─ Grading：choice / short / open 判分策略
   ├─ RAG：抽取 → 切块(800/80) → 向量化 → Milvus → topK 4
   ├─ SQLite + Flyway：持久化数据
   └─ Redis：按 session 保存模型记忆（30 天 TTL，40 条窗口）
```

## 快速开始

### 前置条件

- JDK 21+
- Redis 7+（导师对话记忆必需）
- Milvus 2.4+（仅资料库 RAG 需要）
- 一个 OpenAI-compatible Chat / Embedding 服务

### 1. 启动依赖

Redis：

```bash
docker run -d --name masterypath-redis -p 6379:6379 redis:7-alpine
```

Milvus（可选，仅 RAG 需要）：

```bash
docker compose up -d etcd minio milvus
```

### 2. 启动应用

```bash
./mvnw spring-boot:run
```

或打包后运行：

```bash
./mvnw clean package -DskipTests
java -jar target/masterypath-lc4j-0.0.1-SNAPSHOT.jar
```

打开 <http://localhost:8080>。

### 3. 在页面中配置模型

1. 在侧栏打开 **模型设置**。填写服务商名称、OpenAI 兼容的 Base URL 和 API Key。
2. 点击 **获取模型列表**，再保存服务商。也可以直接保存服务商后手动输入模型 ID。
3. 分别给对话和 Embedding 选择服务商和模型，点击 **测试并应用**。对话设置用于聊天、大纲和教练，从下一次模型调用起生效。Embedding 只在使用资料库时需要，测试会读取实际向量维度。

页面配置存入 SQLite，重启后仍可使用。Embedding 设置用于尚未开始索引的资料库，已有资料库保留原来的模型和向量集合。如果要让已有资料改用另一种 Embedding，可以创建资料库、重新上传源文件，再将学习路径关联到新资料库。

已有部署可以继续使用环境变量作为启动配置。若旧资料库用的是启动配置，可以在页面添加同一 Base URL 的服务商，选择同一模型和维度后应用，旧资料库会继续使用原向量集合，并改用保存的服务商配置。

## Docker

### 构建并运行

```bash
docker build -t masterypath .

docker run --rm -p 8080:8080 \
  -e SPRING_DATA_REDIS_HOST=host.docker.internal \
  -e MILVUS_HOST=host.docker.internal \
  -v masterypath-data:/data \
  masterypath
```

Linux 上使用 `host.docker.internal` 时需要额外加：

```bash
--add-host=host.docker.internal:host-gateway
```

### 一键启动完整栈

```bash
docker compose up -d --build
```

包含：`app` + `redis` + `etcd` + `minio` + `milvus`。

启动后在页面的 **模型设置** 中配置服务商和模型。

> 如果本机已经有 Milvus，只启动应用和 Redis 即可：
>
> ```bash
> MILVUS_HOST=host.docker.internal docker compose up -d --build app redis
> ```
>
> compose 已给 app 配置 `host.docker.internal` 映射，Linux 下也可直接使用。

## 配置项

| 环境变量 | 默认值 | 说明 |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | Docker 镜像内默认 `docker` |
| `MASTERYPATH_DATA_DIR` | `data` | SQLite 目录；Docker 内为 `/data` |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | 启动配置的 OpenAI 兼容地址 |
| `OPENAI_API_KEY` | 空 | 启动配置的 API Key |
| `OPENAI_MODEL` | `gpt-4.1-mini` | 启动配置的对话模型 |
| `EMBEDDING_MODEL` | `Qwen3-Embedding` | 启动配置的向量模型 |
| `EMBEDDING_DIMENSION` | `2560` | 启动配置的向量维度 |
| `MILVUS_HOST` | `127.0.0.1` | Milvus 地址 |
| `MILVUS_PORT` | `19530` | Milvus 端口 |
| `MILVUS_COLLECTION` | `masterypath_chunks` | Milvus collection |
| `SPRING_DATA_REDIS_HOST` | `127.0.0.1` | Redis 地址 |
| `SPRING_DATA_REDIS_PORT` | `6379` | Redis 端口 |

## 主要 API

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/paths` | 创建学习路径 |
| GET | `/api/paths` | 路径列表 |
| GET | `/api/paths/{id}` | 路径详情（模块 / 知识点） |
| POST | `/api/paths/{id}/outline/generate` | 一次性生成知识地图（兼容旧接口） |
| POST | `/api/paths/{id}/outline/draft` | 启动 / 恢复大纲草稿会话 |
| GET | `/api/paths/{id}/outline/draft` | 获取最近一次大纲草稿 |
| POST | `/api/outline-drafts/{id}/answers` | 提交澄清问题回答 |
| POST | `/api/outline-drafts/{id}/revise` | 按修改意见重写草稿 |
| POST | `/api/outline-drafts/{id}/confirm` | 确认草稿并写入学习路径 |
| GET | `/api/paths/{id}/review` | 待复习知识点 |
| POST | `/api/paths/{id}/sessions` | 创建 / 复用学习会话 |
| POST | `/api/chat/sessions/{id}/turns` | 教练对话（SSE） |
| POST | `/api/coach/runs` | 启动 / 恢复单知识点教练 |
| GET | `/api/coach/runs/latest` | 按路径和知识点查询上次运行 |
| GET | `/api/coach/runs/{id}` | 教练运行详情与步骤 |
| POST | `/api/coach/runs/{id}/questions/{qid}/attempts` | 交卷并停留在判分结果 |
| POST | `/api/coach/runs/{id}/questions/{qid}/replace` | 按用户意见更换未作答的题 |
| POST | `/api/coach/runs/{id}/advance` | 推进教练 |
| POST | `/api/coach/runs/{id}/stop` | 停止教练 |
| GET | `/api/sessions/{id}/messages` | 聊天记录 |
| GET | `/api/sessions/{id}/questions` | 题卡历史（含作答） |
| POST | `/api/sessions/{id}/questions/{qid}/attempts` | 提交答案 |
| POST / GET | `/api/libraries` | 创建 / 列出资料库 |
| POST / GET | `/api/libraries/{id}/documents` | 上传 / 列出资料 |
| DELETE | `/api/libraries/{id}` | 删除资料库 |
| DELETE | `/api/documents/{id}` | 删除资料及向量 |

SSE 事件：`token`（增量文本）、`question`（新题卡）、`done`（完整回答）。

## 数据存储

### SQLite（持久化）

`data/masterypath.db`，Flyway 管理表结构。主要表：

- `learning_path` / `module` / `knowledge_point`
- `learning_session`
- `chat_message`
- `question` / `question_attempt`
- `coach_run` / `coach_step`
- `outline_draft_run` / `outline_draft_step`
- `knowledge_library` / `knowledge_document` / `learning_path_library`

### Redis（模型短期记忆）

- key：`masterypath:chat:memory:<sessionId>`
- TTL：30 天；窗口：最近 40 条
- 只影响模型上下文，不影响界面历史。界面历史来自 SQLite；删掉 Redis 后页面仍能恢复聊天记录，但模型会「失忆」。

### Milvus（向量）

- collection：`masterypath_chunks`
- 元数据：`libraryId` / `documentId` / `documentTitle`
- 切块：递归切分，800 字符，重叠 80；检索 topK=4，上下文上限 4000 字符

## 判分与掌握度

- 选择题：按选项 label 或选项正文匹配；答案必须在选项内。
- 简答题：去掉首尾空白后完全匹配即可直接判对。无法匹配时，把题干、参考答案与本次作答单独交给配置的对话模型判分。
- 开放题：模型根据评分要点判断核心要求是否满足，接受符合约束的不同方案。返回正确、部分正确或错误，并保存本次作答反馈。模型无法可靠判分时返回 `ungraded`，可以重试。
- 掌握度：答对 `+0.2`，答错 `-0.1`，部分正确 `+0.1`，最高可推进至 0.75，原分数已达 0.75 时保持原值。达到 0.8 视为掌握。未判分的尝试不计入掌握度或排期。
- 复习由 `ReviewScheduler` 排期。知识点达到 80% 后首次排在 1 天后，连续通过时依次间隔 6 天、上次间隔 × 难度系数（上限 365 天）。答错后仍达标则 10 分钟后再练，跌破 80% 会清空排期，重新掌握后从 1 天开始。侧栏「待复习」汇总已掌握且到期的知识点，可按路径筛选。

## 项目结构

```
src/main/java/com/masterypath/
├── agent/           # 通用 AgentLoop / Action / Planner 抽象
├── chat/            # 导师对话、SSE、答题卡记忆同步
├── coach/           # AI 学习教练
│   ├── action/      # 可插拔动作：讲解、检索、出题、提示、结束等
│   ├── api/         # REST 控制器
│   ├── config/      # AgentLoop 装配
│   ├── domain/      # CoachRun / CoachStep / 状态与步骤类型
│   ├── planning/    # 决策模型、上下文构造
│   ├── repository/  # run / step 持久化
│   ├── service/     # 编排、视图组装、目标校验
│   └── tools/       # 资料检索、错题回顾、题目落库
├── config/          # LangChain4j、Redis ChatMemoryStore
├── learning/
│   ├── controller/  # REST API
│   ├── service/     # 学习域服务
│   ├── entity/      # JPA 实体
│   ├── repository/  # Spring Data JPA
│   ├── dto/         # 视图对象
│   ├── grading/     # choice / short / open 判分策略
│   ├── policy/      # 掌握度、复习排期
│   ├── outline/     # AI 知识地图：草稿会话、解析与落库
│   ├── rag/         # 文档抽取、切块、Milvus 检索
│   ├── mapping/     # 实体 → 视图
│   └── tools/       # 导师可调用工具
└── MasteryPathApplication.java

src/main/resources/
├── static/index.html   # 单文件前端
├── db/migration/       # Flyway 迁移
└── application.yml
```

## 测试

```bash
./mvnw test
```

测试使用 SQLite 内存库和本地 fake OpenAI 端点，不依赖 Redis / Milvus。

## 已知限制

- 单用户、无鉴权；不要直接暴露到公网。
- AI 学习教练目前只覆盖单知识点，讲解以完整步骤返回（非 token 级流式），尚未接入难度分级和多 Agent 协作。
- 同一知识点只保留一个活跃教练 run；前端一次展示一个教练卡片。
- 开放题暂不自动判分。
- 复习策略是简化版 SM-2（只有 correct / partial / incorrect 三档质量、没有手动评分），掌握度仍是独立规则。
- 扫描版 PDF 没有文字层，需要先 OCR。
- 没有多轮对话取消 / 断点续传；SSE 超时 5 分钟。
- 前端使用静态 HTML、CSS 和 JavaScript，直接由应用提供。

## 安全提示

- 不要提交 `application-local.yml`、`.env` 或任何 API Key；`.gitignore` 和 `.dockerignore` 已默认排除。
- 页面保存的 API Key 位于后端 SQLite 文件中。请限制数据目录及备份的访问权限。
- 如果 Key 曾经被提交过，请立即轮换并清理 git 历史。
- 项目默认没有登录 / 权限控制，部署到公网前请自行加鉴权。

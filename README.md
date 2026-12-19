# MasteryPath

> 掌握式学习系统：AI 生成知识地图 → 逐点学习 → 出题判分 → 掌握度与复习排期。

MasteryPath 是一个基于 **Spring Boot + LangChain4j** 的学习系统。它不是一次性的问答工具，而是把学习目标拆成模块和可检验的知识点，用 AI 导师对话、题卡判分和掌握度模型驱动完整的学习闭环。

## 功能

- **AI 知识地图**：先通过澄清问题卡了解基础与偏好，生成草稿后支持对话式修改，确认后再写入模块和可检验知识点。
- **掌握式学习**：每个知识点维护掌握度；答对 +0.2、答错 -0.1，达到 0.8 视为掌握。
- **复习排期**：SM-2 风格；答对按 1 天 → 6 天 → 间隔 × 难度系数推进，答错 10 分钟后快速复习，难度系数下限 1.3。
- **AI 导师对话**：SSE 流式输出；按 session 维护上下文，自动注入当前路径、模块、知识点和掌握度。
- **AI 学习教练**：按「观察 → 决策 → 执行 → 记录」循环，支持讲解、出题、资料检索、错题回顾、渐进提示，直到掌握或触发停止条件。
- **题卡**：导师通过工具出选择题 / 简答题 / 开放题；选择题和简答题确定性判分，结果实时更新掌握度。
- **答题卡与导师记忆同步**：在题卡上作答后，作答事件会写入导师的对话记忆，模型下一轮不会误以为你还没作答。
- **资料库 RAG**：上传 Markdown / TXT / 文本型 PDF，切块、向量化写入 Milvus；对话时按关联资料库检索并注入引用。
- **单文件前端**：`src/main/resources/static/index.html`，无需 Node 构建。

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
- **暂停恢复**：出题后 run 进入 `WAITING_ANSWER`；答题卡提交后调用 `advance`，把作答作为观察结果继续下一轮。
- **硬限制**：最多 12 步、连续 3 次未答对停止、达到掌握目标自动结束。
- **可观测**：每次运行和每一步都落库（`coach_run` / `coach_step`），前端以时间线展示。
- **隔离**：教练使用独立的 `coach` session，与自由对话的 `study` session 分开。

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

### 2. 配置模型

```bash
export OPENAI_BASE_URL=https://api.openai.com/v1
export OPENAI_API_KEY=sk-...
export OPENAI_MODEL=gpt-4.1-mini

# 仅 RAG 需要；维度必须与 embedding 模型一致
export EMBEDDING_MODEL=text-embedding-3-small
export EMBEDDING_DIMENSION=1536
```

> 默认配置是 `EMBEDDING_MODEL=Qwen3-Embedding`、`EMBEDDING_DIMENSION=2560`。换模型时两个值要一起改，否则 Milvus 会因维度不一致报错。改变维度后还需要删除旧 collection，或换一个 `MILVUS_COLLECTION` 名称。

### 3. 启动应用

```bash
./mvnw spring-boot:run
```

或打包后运行：

```bash
./mvnw clean package -DskipTests
java -jar target/masterypath-lc4j-0.0.1-SNAPSHOT.jar
```

打开 <http://localhost:8080>。

> 如果本地存在 `src/main/resources/application-local.yml`，它会覆盖上面的环境变量。该文件已被 `.gitignore` 忽略，不要提交。

## Docker

### 构建并运行

```bash
docker build -t masterypath .

docker run --rm -p 8080:8080 \
  -e OPENAI_API_KEY=sk-... \
  -e OPENAI_BASE_URL=https://api.openai.com/v1 \
  -e OPENAI_MODEL=gpt-4.1-mini \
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
OPENAI_API_KEY=sk-... \
OPENAI_BASE_URL=https://api.openai.com/v1 \
OPENAI_MODEL=gpt-4.1-mini \
EMBEDDING_MODEL=text-embedding-3-small \
EMBEDDING_DIMENSION=1536 \
docker compose up -d --build
```

包含：`app` + `redis` + `etcd` + `minio` + `milvus`。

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
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | OpenAI-compatible 地址 |
| `OPENAI_API_KEY` | 空 | API Key |
| `OPENAI_MODEL` | `gpt-4.1-mini` | 对话模型 |
| `EMBEDDING_MODEL` | `Qwen3-Embedding` | 向量模型 |
| `EMBEDDING_DIMENSION` | `2560` | 向量维度，必须与模型一致 |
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
| POST | `/api/chat/sessions/{id}/turns` | 导师对话（SSE） |
| POST | `/api/coach/runs` | 启动 / 恢复单知识点教练 |
| GET | `/api/coach/runs/{id}` | 教练运行详情与步骤 |
| POST | `/api/coach/runs/{id}/advance` | 作答后推进教练 |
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
- 简答题：规范化后精确匹配。
- 开放题：当前返回 `ungraded`，不做自动判分。
- 掌握度：答对 `+0.2`，答错 `-0.1`，`>=0.8` 视为掌握（`MasteryPolicy` 中的占位规则，可替换）。
- 复习：SM-2 风格调度（`ReviewScheduler`）；correct / partial / incorrect 映射为质量 5 / 3 / 2；答对间隔 1 天 → 6 天 → 间隔 × 难度系数（上限 365 天），答错重置并在 10 分钟后复习；难度系数下限 1.3。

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
- 前端是单文件，没有构建步骤和组件化。

## 安全提示

- 不要提交 `application-local.yml`、`.env` 或任何 API Key；`.gitignore` 和 `.dockerignore` 已默认排除。
- 如果 Key 曾经被提交过，请立即轮换并清理 git 历史。
- 项目默认没有登录 / 权限控制，部署到公网前请自行加鉴权。

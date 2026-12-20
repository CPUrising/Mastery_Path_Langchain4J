# 03 · 原型与 PoC

> 对应作业 §3 交付物 3：仓库中的可运行代码（附链接与运行说明），如有可能已部署应用的访问地址与试用账号；附简短说明，解释实现覆盖了什么、省略了什么。
> 当前仓库可作为原型运行；**未提供公网部署地址与试用账号**（单用户、无鉴权，见 §5）。

## 1. 仓库与访问

| 项 | 内容 |
| --- | --- |
| 仓库 | 课程团队仓库 `Mastery_Path_Langchain4J`（README 中公开地址：<https://github.com/Weizihao-2006/Mastery_Path_Langchain4J>；上游可 fork/私有化部署） |
| 技术栈 | Java 21 · Spring Boot 3.5.16 · LangChain4j 1.24.1-beta34 · SQLite（JPA + Flyway）· Redis 7 · Milvus 2.6（可选）· 原生静态前端 |
| 入口 | 后端同时提供 API 与页面：<http://localhost:8080> |
| 部署形态 | 本地 JDK 运行（需要 Redis）或 Docker Compose 单机部署（`Dockerfile` + `docker-compose.yml`） |
| 数据位置 | 本地 `data/masterypath.db`（`MASTERYPATH_DATA_DIR` 可改）；Compose 使用 `masterypath-data:/data` 卷 |
| 已部署地址 / 试用账号 | **无**。本期定位为单用户本地应用，未部署公网实例；不设账号体系（见 §5 与 [07](07-open-issues-risks.md)） |

## 2. 运行说明

### 2.1 Docker Compose（完整能力，推荐演示）

```bash
docker compose up -d --build
```

- 启动 `app`（8080）、`redis`、`etcd`、`minio`、`milvus`；浏览器打开 <http://localhost:8080>。
- 仅演示大纲、教练与复习、不上传资料库时，可只启动应用与 Redis：`docker compose up -d --build app redis`。
- 端口：`APP_PORT`（默认 8080）、`REDIS_PORT`（默认 6379）、`MILVUS_PORT`（默认 19530）、`MILVUS_METRICS_PORT`（默认 9091）。
- 查看日志：`docker compose logs -f app`。
- 数据持久化在命名卷 `masterypath-data`（容器内 `/data`）。应用以非 root 用户运行，启动时按需连接 Milvus。

### 2.2 本地 JDK 21 运行

前提：JDK 21（已装 Maven Wrapper，无需单独装 Maven）＋ Redis。

```powershell
# 1) 启动依赖（Windows PowerShell，仓库根目录）
docker compose up -d redis
# 需要资料库时追加：
docker compose up -d etcd minio milvus

# 2) 启动应用（如本机 JAVA_HOME 指向无效目录，先显式设置）
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd spring-boot:run
```

macOS / Linux 等价命令：`./mvnw spring-boot:run`。启动后打开 <http://localhost:8080>。

### 2.3 首次使用（模型设置）

1. 打开页面左下角 **模型设置**。
2. 填写服务商名称、OpenAI 兼容 Base URL（如 `https://api.openai.com/v1`）与 API Key；点 **获取模型列表** 选择模型（也可手动输入模型 ID）。
3. 对 **对话模型** 点 **测试并应用**；若使用资料库，再对 **Embedding 模型** 执行同样操作（测试会返回并记录向量维度）。
4. 容器内访问宿主机模型服务时，Base URL 可用 `host.docker.internal`。

> 环境变量 `OPENAI_BASE_URL`、`OPENAI_API_KEY`、`OPENAI_MODEL`、`EMBEDDING_MODEL`、`EMBEDDING_DIMENSION` 仅作未在页面配置时的兼容回退；页面应用的配置优先并持久化在 SQLite。模型配置保存在本地数据库中，公开部署前应保护该数据库文件。

### 2.4 运行自动化测试（本次实测命令）

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.11'
.\mvnw.cmd test
```

2026-12-20 执行：**Tests run: 46, Failures: 0, Errors: 0, Skipped: 0**（10 个测试类，详见 [04](04-poc-evaluation.md)）。测试通过内嵌 `InMemoryChatMemoryStore` 与本地假 OpenAI HTTP 服务运行，**不需要外部模型或 Redis/Milvus**。

## 3. 实现覆盖了什么

### 3.1 功能地图

| 能力 | 已实现内容 | 主要入口 / 页面 | 证据 |
| --- | --- | --- | --- |
| 学习路径 | 新建路径（主题、目标、可选绑定多个资料库）、列表、详情、统计（已掌握/学习中/未开始/待复习） | 学习空间、`POST/GET /api/paths` | `LearningController`、`LearningService.createPath/listPaths`、`static/index.html` |
| 大纲生成 | ① 一次性生成（AI 直接返回模块与知识点并落库）；② 对话式草稿：澄清 2–4 问 → 草稿 → 多轮修改 → 确认落库 / 取消 | 路径详情页、`POST /api/paths/{id}/outline/generate`、`/outline/draft` 系列 | `OutlineService`、`OutlineAssistant`、`OutlinePlanParser`、`OutlineDraftService`、`OutlineDraftPlanner`、`OutlineDraftController` |
| 手动编辑大纲 | 添加模块、添加知识点（类型限定 `memory/procedure/concept/design`） | 路径详情页 | `LearningController.addModule/addKnowledgePoint` |
| 学习教练循环 | 6 动作（讲解、检索、回顾错题、提示、出题、结束）；12 步上限；连续 3 次未答对自动停止；答题→判分→观察→继续/完成；复习模式须作答验证 | 路径详情右侧教练面板、`/api/coach/runs*` | `CoachService`、`CoachPlanner`、`coach/action/*`、`CoachLoopConfig` |
| 教练内提问与换题 | 教练会话内随时聊天答疑；显式要求换题时由工具或 REST 替换当前未答题 | 对话输入框 | `CoachAssistant`、`CoachToolProvider`、`CoachController` |
| 题目与判分 | 选择题（选项标签/正文归一化比对）、简答题（精确匹配 → 模型判分）、开放题（模型按评分要点判分）；`ungraded` 不计分可重试；历史作答可回看 | 教练面板、`POST /api/coach/runs/{run}/questions/{q}/attempts`、`/api/sessions/{id}/questions/{q}/attempts` | `ChoiceGrader` / `ShortAnswerGrader` / `OpenGrader` / `ModelAnswerGrader`、`GraderRegistry`、`CoachMistakeReader` |
| 掌握度与复习 | 掌握度 0.8 门槛；+0.2/−0.1/部分正确最多到 0.75；SM-2 风格排期（1 天→6 天→×EF，失败 10 分钟后重来）；待复习列表与首页统计 | 待复习页、路径概览 | `MasteryPolicy`、`ReviewScheduler`、`LearningService.reviewTargets`、`/api/paths/{id}/review` |
| 普通导师聊天 | 流式 SSE；可调用 `createQuestion` / `gradeAnswer` 两个工具；题卡写入后可在页面作答并通知导师记忆 | 对话面板、`POST /api/chat/sessions/{id}/turns` | `TutorAssistant`、`LearningTools`、`TutorMemoryNotifier`、`ChatController` |
| 对话记忆 | 每会话 40 条消息窗口，Redis 持久化（默认 TTL 30 天）；全量消息落 SQLite 供回看 | 任意会话 | `AiConfig`、`RedisChatMemoryStore`、`LearningService.history` |
| 聊天附件 | PNG/JPG 截图（≤5 MB、≤1600 万像素）、Markdown/TXT/文本型 PDF（合计 ≤12,000 字符）；每消息 ≤3 个且 ≤10 MB；随消息保存可下载 | 聊天输入框（教练会话） | `ChatUploads`、`ChatAttachmentAugmentor`、`ChatController`、`V12__chat_attachments.sql` |
| 资料库与 RAG | 创建/删除资料库；上传文档（≤20 MB）并切块向量化（800/80）写入 Milvus；路径绑定资料库；提问/教练检索 topK=4 作为参考材料并标注 `[资料n]` | 资料库页、`/api/libraries*` | `LibraryService`、`KnowledgeDocumentService`、`DocumentTextExtractor`、`MilvusVectorStore` |
| 模型设置 | 服务商增改、模型列表发现、对话/Embedding 测试并应用；资料库首次上传绑定 Embedding 配置并生成独立 collection | 页面左下模型设置对话框、`/api/model-settings*` | `ModelSettings`、`ModelSettingsStore`、`OpenAiModelProvider`、`RuntimeModels` |
| 数据迁移与持久化 | Flyway V1–V12（含 `V8` Java 迁移将 `coach` 模式加入 CHECK）；JPA 实体；SQLite 单文件 | 应用启动 | `src/main/resources/db/migration/*`、`src/main/java/db/migration/V8__SessionCoachMode.java` |
| 容器化 | 多阶段 `Dockerfile`（Maven 构建 → Temurin JRE，非 root、`/data` 卷、75% 内存上限）与完整 `docker-compose.yml` | `docker compose up` | `Dockerfile`、`docker-compose.yml` |

### 3.2 页面视图（静态单页）

| 视图 | 覆盖内容 |
| --- | --- |
| 学习空间（首页） | 背景学习风景 canvas、统计卡（知识点/已掌握/待复习）、路径搜索与卡片、新建路径对话框（含资料库多选） |
| 待复习 | 按路径筛选的到期知识点列表，进入后绑定对应知识点开启教练/复习 |
| 资料库 | 资料库创建、详情、文档上传（`.md/.markdown/.txt/.pdf`）与删除 |
| 路径详情 | 目标展示、掌握概览环与分项统计、绑定资料库标签、大纲生成/大纲草稿与确认、模块与知识点列表 |
| 教练/对话面板 | 步骤时间线（讲解/出题/观察/资料/错题/提示/完成）、题卡作答、聊天输入与附件、换题 |
| 模型设置对话框 | 服务商配置、获取模型列表、测试并应用对话/Embedding 模型 |

### 3.3 静态规模

| 项 | 数量 |
| --- | --- |
| 后端 Java 源文件 | 142 个（`src/main/java` 下 `com/masterypath` 各包 + 1 个 Java 迁移） |
| Flyway 迁移 | 12 个版本（11 个 SQL + 1 个 Java） |
| REST 处理方法 | 42 个（路径/大纲 14、教练 7、大纲草稿 7、聊天 3、资料库与文档 6、模型设置 5；其中聊天同一路径区分 JSON 与 multipart） |
| 前端静态文件 | `index.html`（约 1,380 行）+ `workspace.css` / `model-settings.css` + `coach-learning.js` / `landscape.js` / `model-settings.js` |
| 测试 | 10 个测试类、46 个用例（全部通过，2026-12-20） |

## 4. 省略了什么 / 简化了什么

| # | 省略或简化内容 | 现状与影响 | 如需补齐的入口 |
| --- | --- | --- | --- |
| 1 | 用户账号、鉴权、多租户 | 无登录，任何能访问端口的人可读写；`settings` 与 API Key 存在 SQLite 明文列 | 见 [05](05-production-progress.md) 与 [07](07-open-issues-risks.md) R-02 |
| 2 | 生成型练习卷 / 题库管理 / 标签 | 第二部分设计过的 `deep_question` 题卷与题库分组未迁移；只有题目历史与待复习，没有独立刷题页 | 若需要，复用 `question` 表加题卷表与状态机 |
| 3 | 大纲质量离线评测 CLI | 无 `OutlineEvalCli`、F1/有界/无环指标；大纲质量只能人工观察与结构校验 | 在 `OutlinePlanParser` 之上加 CLI 与黄金集 |
| 4 | 动态切换模式 / scratch 路径 / hand-off 卡片 | 会话 `mode` 在创建时确定（`outline/study/review/coach`）；无「切换模式」按钮与导航卡片 | 前端与 `LearningService.createSession` 扩展 |
| 5 | 资料库之外的资料自动索引 | 聊天附件不进入向量库；资料库只接受 md/txt/文本型 PDF，扫描 PDF 需先 OCR；无目录扫描 | `KnowledgeDocumentService` / `DocumentTextExtractor` |
| 6 | 多模态对话的 Redis 记忆保真 | 图片/文档只在**当轮**注入，模型窗口只保存原文字/标题（`storeRetrievedContentInChatMemory(false)`）；后续追问需重传 | 若要记住图片，需扩展记忆序列化策略并评估体积 |
| 7 | Milvus 不可用时的降级与本地向量方案 | `MilvusVectorStore` 懒连接允许启动，但上传/检索会失败；无内存/文件回退 | 增加 `EmbeddingStore` 适配器或启动检查 |
| 8 | Redis 不可用时的降级 | 记忆读写失败会导致对话回合失败（未捕获降级） | 捕获后降级为无记忆/内存，并提示用户 |
| 9 | 国际化和无障碍完善 | 界面仅中文；无英文键表、无路由；暗色主题未提供；窄屏体验有限 | `index.html`/CSS 与文案抽取 |
| 10 | 性能与成本指标 | 无调用记录/费用统计/延迟看板；未做并发压测 | 增加 timings/token 日志或 Micrometer |
| 11 | 判分与掌握的置信控制 | 线性规则无难度权重、无遗忘曲线；模型判分无缓存/重试上限之外的预算 | 设计实验标定（见 [04](04-poc-evaluation.md)） |
| 12 | 题目/资料的删除与合规 | 删除资料库会尽力删 Milvus 向量再删库；无软删除、无导出/审计日志 | `LibraryService.delete`、`KnowledgeDocumentService.delete` |
| 13 | 题卡式附件在普通导师会话 | 附件只允许在 **教练会话（`mode=coach`）** 的聊天下发送；普通聊天会话不允许上传 | `ChatController.reply` 的 `coach` 判断 |

## 5. 部署与试用说明（为何没有部署地址/账号）

- 本仓库默认**单用户、本地优先**：无登录，数据与 API Key 都在 SQLite。将其暴露到公网会让任何访问者读取/修改学习数据并使用已保存的模型凭据，因此本期不提供公网已部署实例与试用账号。
- 课内演示建议：本机 `docker compose up -d --build`（或提前录制演示视频作为备份），现场使用演讲者自己的模型服务；演示后停止容器。
- 若评审需要远程访问：至少应在前置代理加 HTTP Basic/OIDC 与 HTTPS，并限制端口暴露（不在当前实现范围内，登记为 [07](07-open-issues-risks.md) R-02 / 05 的「仍有缺口」）。

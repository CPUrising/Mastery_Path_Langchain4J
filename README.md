<div align="center">

# MasteryPath

**为自学设计的 AI 学习工作台**

告诉教练你想学什么，制定一份能跟着练的学习计划。<br>
按知识点提问、做题和复习，随时看见自己已经掌握了什么。

[功能](#功能) · [界面预览](#界面预览) · [快速开始](#快速开始) · [模型设置](#模型设置)

**Java 21 · Spring Boot · LangChain4j · Docker Compose**

</div>

![MasteryPath 学习空间，展示最近学习的路径、掌握进度和待复习数量](docs/images/workspace.png)

## 功能

| 功能 | 你可以做什么 |
| --- | --- |
| **定制学习路径** | 从「准备 Java 后端面试」这样的目标出发。教练先了解你的基础和偏好，再生成可修改的学习大纲。 |
| **随时向教练提问** | 围绕当前知识点聊天。做题时可以要提示、质疑选项，也可以直接说「这题太抽象，换一道有具体例子的」。 |
| **练习与作答反馈** | 做选择题、简答题和开放题。简答题支持等价表述，开放题按评分要点给出反馈。交卷后可以针对自己的答案继续追问。 |
| **掌握度与间隔复习** | 在路径中查看各知识点的掌握进度。从「待复习」汇总页筛选已掌握且到期的知识点，点开就能练。 |
| **自己的资料库** | 上传 Markdown、TXT 或有文字层的 PDF，并关联到学习路径。教练可检索资料片段并标注引用。 |
| **截图答疑与聊天附件** | 在教练输入框粘贴截图，或上传 PNG、JPG、Markdown、TXT 和有文字层的 PDF。教练可以围绕附件答疑，文件随对话保留。 |
| **页面配置模型** | 添加 OpenAI 兼容服务商，获取可选模型或手动输入模型 ID，分别测试和应用对话模型与 Embedding 模型。 |

## 界面预览

![学习路径和教练练习区，显示模块进度、当前练习题以及换题按钮](docs/images/coach.png)

界面使用示例数据。手机端也可以查看学习路径、练习和复习。

## 快速开始

在终端获取源码，后续命令均在仓库目录下运行。

```bash
git clone https://github.com/Weizihao-2006/Mastery_Path_Langchain4J.git
cd Mastery_Path_Langchain4J
```

### Docker Compose

准备好 Docker 和 Compose。首次体验大纲、教练和复习，可以只启动应用和 Redis。

```bash
docker compose up -d --build app redis
```

如果也想上传资料并让教练引用，启动包含 Milvus 的完整服务。

```bash
docker compose up -d --build
```

打开 [http://localhost:8080](http://localhost:8080)，完成下方的[模型设置](#模型设置)即可开始。用 `docker compose logs -f app` 查看启动日志。

### 用 JDK 本地运行

准备 JDK 21 并启动 Redis。如果要使用资料库，再启动 Milvus 及其依赖。

```bash
docker compose up -d redis
# 需要资料库时执行下行
docker compose up -d etcd minio milvus
```

macOS / Linux

```bash
./mvnw spring-boot:run
```

Windows PowerShell

```powershell
.\mvnw.cmd spring-boot:run
```

前端由 Spring Boot 一起提供，浏览器访问 [http://localhost:8080](http://localhost:8080)。

## 模型设置

1. 打开侧栏的 **模型设置**。填写服务商名称、OpenAI 兼容的 Base URL，以及服务商要求的 API Key。
2. 点击 **获取模型列表** 查看可用模型，再保存服务商。也可以直接保存，然后手动输入模型 ID。
3. 选择 **对话模型**，点击 **测试并应用**。如果要上传资料并建立索引，也需要为 **Embedding 模型**执行同样的操作。

模型配置保存在 SQLite 中，重启后仍可使用。已经索引的资料库会继续使用原来的 Embedding 模型。更换已有资料的向量模型时，可以新建资料库、重新上传源文件，再将学习路径关联过去。

> 容器使用宿主机上的模型服务时，可在 Base URL 中使用 `host.docker.internal` 指向宿主机。

图片答疑需要支持图片输入的对话模型。附件随本轮问题送给模型，可在聊天记录中打开或下载。每条消息最多 3 个附件，合计不超过 10 MB，单张图片不超过 5 MB。文字附件合计最多 12,000 字符，扫描版 PDF 需要先做 OCR。

## 部署与数据

| 配置 | 从哪里设置 |
| --- | --- |
| Web 端口 | Compose 的 `APP_PORT`，默认 `8080`。 |
| Redis | 本地默认 `127.0.0.1:6379`，可用 `SPRING_DATA_REDIS_HOST` 和 `SPRING_DATA_REDIS_PORT` 调整。Compose 中应用直接连接 `redis` 服务。 |
| Milvus | 本地默认 `127.0.0.1:19530`。Compose 默认连接 `milvus` 服务，连接已有实例时可设 `MILVUS_HOST`。 |
| SQLite 数据 | 本地默认 `data/masterypath.db`。Compose 使用 `masterypath-data` 卷保存应用数据和模型配置。 |

<details>
<summary>通过环境变量配置模型</summary>

自动化或已有部署可以通过 `OPENAI_BASE_URL`、`OPENAI_API_KEY`、`OPENAI_MODEL` 提供初始模型配置。使用资料库时，可同时配置 `EMBEDDING_MODEL` 和 `EMBEDDING_DIMENSION`。页面上已应用的模型设置优先。

</details>

项目目前适合本地或受控环境中的单用户使用。请保护含有 API Key 的 SQLite 文件和备份。公开部署前应配置访问控制。

---

项目设计受到 [DeepTutor](https://github.com/HKUDS/DeepTutor) 启发。欢迎在 [Issues](https://github.com/Weizihao-2006/Mastery_Path_Langchain4J/issues) 分享使用反馈。

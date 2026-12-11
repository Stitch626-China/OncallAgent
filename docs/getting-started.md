# 本地运行指南

Agent Java 的 Java 后端、Vue 工作台和官方 CLS MCP 在主机运行。Docker Compose 管理 etcd、MinIO、Milvus、Attu 与 Alertmanager。

## 准备工具

安装 JDK 17+、Maven 3.9+、Node.js 22 LTS、npm、Docker 和 Compose v2。确认 Docker 引擎处于运行状态：

```bash
java -version
mvn -version
node --version
npm --version
docker info
docker compose version
```

各平台准备方法见 [macOS](setup/macos.md)、[Linux](setup/linux.md) 和 [Windows](setup/windows.md)。以下命令从仓库根目录执行。

## 配置

首次使用时创建两份本地 JSON；对应文件已存在时跳过复制。

```bash
cp config/project.template.json config/project.json
cp config/user.project.template.json config/user.project.json
```

Windows 命令提示符使用 `copy` 和反斜线路径：

```bat
copy config\project.template.json config\project.json
copy config\user.project.template.json config\user.project.json
```

编辑 `user.project.json`：

| 配置 | 需要填写或检查 |
|---|---|
| `llm.apiKey` | 有效的 Qwen API key |
| `llm.chatModel`、`llm.embeddingModel` | 账号可调用的模型 |
| `llm.modelCapabilities` | 以聊天模型名称为键，填写 `contextWindowTokens` |
| `llm.rerankModel`、`llm.rerankUrl` | 账号可调用的 rerank 模型及地址，默认值在基础模板 |
| `llm.embeddingDimensions`、`vectorStore.vectorDimension` | 均为 1024 |
| `clsMcpServer.secretId`、`secretKey` | 腾讯云日志查询凭据 |
| `clsLogUpload.region`、`endpoint`、`topicId` | 需要上传开发日志时填写实际日志主题信息 |
| `prometheusAlerts.sources` | 有效的 Prometheus v1 / Alertmanager v2 来源；无外部 Prometheus 时只保留本地 Alertmanager |
| `aiopsDemo.password` | 需要导入演示 SOP 时填写 |

两份 JSON 必须存在；对象递归合并，数组和标量由用户配置整体覆盖。默认后端为 8081，SQLite 为 `var/agent-java.db`，Milvus collection 为 `agent_java_knowledge`。

修改后端端口时同时调整 `frontend.apiBaseUrl` 和 `aiopsDemo.backendBaseUrl`；修改 CLS MCP 端口时同时调整 `mcp.clsSseUrl`。前端只注入标题和 API 地址。配置修改后重启对应进程。

可选运行参数：

| 配置 | 默认 | 说明 |
|---|---|---|
| `backend.readyCacheSeconds` | `30` | `/ready` 复用最近一次依赖检查的秒数，`0` 关闭 |
| `mcp.catalogCacheSeconds` | `60` | MCP 工具目录按连接缓存的秒数，`0` 关闭；连接变更立即失效 |
| `auth.sessionTtlDays` | `30` | 登录会话有效期，过期后需重新登录 |
| `mcp.toolTimeoutSeconds` | — | 慢工具的超时下限，实际取连接超时与下限的较大值，最高 300 秒 |

`mcp.toolTimeoutSeconds` 按工具名配置，例如 `{"TextToSearchLogQuery": 60}`；它只提高下限，不缩短连接页面设置的超时。

## 启动

macOS / Linux：

```bash
./scripts/start-local.sh
```

Windows：

```bat
.\scripts\start-local.bat
```

启动器自动安装缺失的 Node 依赖，按端口检查并启动容器、MCP、Java 后端和 Vite。Java 未运行时会先打包。它不创建配置文件，也不重启已监听的服务。

工作台：<http://127.0.0.1:5175>；API：<http://127.0.0.1:8081>；MCP：<http://127.0.0.1:3000/sse>。

## 分别启动

已有基础设施或需要前台查看输出时，先安装依赖：

```bash
npm ci
docker compose -f infra/compose.yaml up -d --wait etcd minio milvus attu alertmanager
node scripts/start-mcp.mjs
```

已有对应服务时跳过其启动命令。MCP 在后台运行，PID 输出到终端，日志写入 `var/mcp.log`。

在一个终端运行后端：

```bash
mvn -q -DskipTests package
java -jar target/agent-java-0.1.0.jar
```

在另一个终端运行前端：

```bash
npm --workspace apps/frontend run dev -- --host 127.0.0.1 --port 5175 --strictPort
```

后端启动自动执行 SQLite SQL 迁移。Java 默认从工作目录读取配置，也可通过 `-Dagentjava.root=/path/to/repository` 指定根目录。

## 确认就绪

```bash
curl -i http://127.0.0.1:8081/health
curl -i http://127.0.0.1:8081/config/check
curl -i http://127.0.0.1:8081/ready
curl -i http://127.0.0.1:8081/health/mcp
```

Windows PowerShell 使用 `curl.exe`。接口均位于后端根路径，不带 `/api` 前缀。存活检查不请求外部服务；配置和就绪检查真实访问 SQLite、Milvus、Qwen 与 MCP。成功返回 200，依赖或配置失败返回 503，具体结果见 `data.dependencies`。

注册账号后，在知识库上传文档并等待索引；在 MCP 页面新建、检查并启用连接；在聊天中选择 Prompt、Skill 并提问。诊断需要活动告警、可检索的 SOP 和真实日志输入。账号下的 MCP 连接需要单独创建。

## 日志与重启

自动启动的后端和前端分别记录 `var/backend.log`、`var/frontend.log`，PID 文件为 `var/backend.pid`、`var/frontend.pid`。MCP 只记录日志，PID 由命令输出。手动前台服务用 Ctrl+C 停止。

修改后端代码或配置时，先核对并停止 Java 进程，再运行启动器。后端运行期间不要覆盖已打开的 jar。PID 文件可能残留，停止前核对命令行。详细操作见 [运维与监控](operations-and-monitoring.md)。

## 验证与联调

```bash
./scripts/check.sh
```

此脚本使用 Bash；Windows 可用 Git Bash 或逐项执行 README 中的检查命令。

[日志与告警联调](tutorials/real-log-and-alert.md) 说明显式开发数据操作和真实服务验收顺序。普通启动不上传日志、不发布告警、不创建演示账号或导入 SOP。

# OncallAgent

OncallAgent（Agent Java / SignalOps）是中文 AIOps 智能运维工作台。Spring Boot 提供 HTTP API 和 SSE，AgentScope 驱动聊天工具调用与诊断推理，Vue 3 提供操作界面。SQLite 保存会话、文档、证据和后台任务，Milvus 保存知识向量，官方 CLS MCP Server 提供腾讯云日志查询工具。

## 相关项目与设计参考

本项目与若干开源 AIOps / RAG / Agent 项目在问题域、架构或技术栈上相近，仅用于对比和上下文说明，不是依赖。详见 [同类项目与设计参考](docs/related-projects.md)。

## 功能

| 模块 | 能力 |
|---|---|
| 账号 | 注册、登录、注销、认证恢复、会话有效期，用户资源隔离 |
| 聊天 | 持久会话、AgentScope ReAct 工具调用、SSE、工具审计、引用和反馈 |
| Prompt 与 Skill | 用户 Prompt 管理、标准 SKILL.md 上传、选择与按需正文加载 |
| 会话记忆 | 手动压缩、每 30 轮压缩、70% 上下文占用自动压缩，摘要与原始历史分别保存 |
| 知识库 | Markdown/PDF 上传、切分预览、重复检测、覆盖、删除、后台索引及重试 |
| 检索 | 1024 维 Embedding、Milvus/BM25L 并行召回、RRF 融合、Qwen rerank、来源排名与已删除来源跳过提示 |
| MCP | 用户连接管理、SSE/Streamable HTTP、工具发现、检查、超时和重试 |
| 智能诊断 | 活跃告警、规划、工具执行、重规划、报告、CLS 日志证据、分页历史及案例库 |
| 后台任务 | SQLite 持久队列、租约、心跳、恢复、取消、重试和事件回放 |
| 运行状态 | 存活、依赖就绪、配置检查、JSON 请求指标与结构化日志 |

## 运行环境

| 工具 | 要求 | 用途 |
|---|---|---|
| JDK | 17 或更高 | 编译与运行 Java 后端；Maven 编译目标为 Java 17 |
| Maven | 3.9 或更高 | 依赖管理、测试、打包 |
| Node.js / npm | 推荐 Node.js 22 LTS | Vue、共享契约、文档和官方 CLS MCP |
| Docker / Compose | Docker Engine 或 Desktop，Compose v2 | 本地向量与告警基础设施 |
| 模型服务 | 可用的 Qwen API key 与模型权限 | 聊天、Embedding、rerank |
| 腾讯云 CLS | SecretId、SecretKey 和日志主题 | 日志查询及可选开发数据上传 |

先确认工具可用且 Docker 引擎已经启动：

```bash
java -version
mvn -version
node --version
npm --version
docker info
docker compose version
```

平台准备步骤见 [macOS](docs/setup/macos.md)、[Linux](docs/setup/linux.md)、[Windows](docs/setup/windows.md)。以下命令均从仓库根目录执行。

## 1. 创建配置

仅在首次使用、对应文件尚不存在时复制模板；已有配置时直接编辑。

macOS / Linux：

```bash
cp config/project.template.json config/project.json
cp config/user.project.template.json config/user.project.json
```

Windows 命令提示符：

```bat
copy config\project.template.json config\project.json
copy config\user.project.template.json config\user.project.json
```

两份 JSON 均须存在且语法合法。`project.json` 提供基础值，`user.project.json` 提供覆盖值：对象递归合并，数组和标量整体替换。本地配置被 Git 忽略，仓库提供模板。

编辑 `config/user.project.json`，按自己的账号权限和日志主题填写配置。例如：

```json
{
  "llm": {
    "apiKey": "填写 Qwen API key",
    "chatModel": "qwen3.7-max",
    "embeddingModel": "text-embedding-v4",
    "modelCapabilities": {
      "qwen3.7-max": { "contextWindowTokens": 1000000 }
    }
  },
  "clsMcpServer": {
    "secretId": "填写腾讯云 SecretId",
    "secretKey": "填写腾讯云 SecretKey"
  },
  "clsLogUpload": {
    "region": "ap-beijing",
    "endpoint": "https://ap-beijing.cls.tencentcs.com",
    "logsetId": "填写日志集 ID",
    "topicId": "填写日志主题 ID"
  }
}
```

模型名称和上下文窗口示例来自模板。更换聊天模型时，`llm.modelCapabilities` 中的键必须与 `llm.chatModel` 一致，窗口大小按实际模型填写。Embedding 与 Milvus 的维度均须为 **1024**。基础模板已提供聊天 API、rerank 地址与默认 rerank 模型；使用账号须具备对应调用权限。

| 配置 | 模板默认值 / 用途 |
|---|---|
| `backend.host`、`backend.port` | `127.0.0.1`、`8081`，后端监听地址 |
| `backend.memoryDatabaseUrl` | `jdbc:sqlite:./var/agent-java.db`，业务数据库 |
| `backend.readyCacheSeconds` | `30`，`/ready` 依赖检查结果缓存秒数，`0` 表示不缓存 |
| `auth.sessionTtlDays` | `30`，登录会话有效期天数，过期后需重新登录 |
| `frontend.title`、`frontend.apiBaseUrl` | 界面标题、`http://127.0.0.1:8081` |
| `llm.baseUrl`、`llm.rerankUrl` | DashScope 聊天/Embedding 与独立 rerank 地址 |
| `vectorStore.uri`、`vectorStore.collectionName` | `http://localhost:19530`、`agent_java_knowledge` |
| `clsMcpServer.port`、`mcp.clsSseUrl` | `3000`、`http://127.0.0.1:3000/sse` |
| `mcp.catalogCacheSeconds` | `60`，MCP 工具目录缓存秒数，`0` 表示不缓存 |
| `prometheusAlerts.sources` | Prometheus v1 或 Alertmanager v2 告警 API 来源 |
| `clsLogUpload` | 显式开发日志上传的地域、endpoint 和主题 |
| `aiopsDemo` | SOP 导入使用的账号；需填写 password，backendBaseUrl 指向实际后端 |

没有外部 Prometheus 时，可在用户配置中只保留本地 Alertmanager。数组会整体替换：

```json
{
  "prometheusAlerts": {
    "sources": [
      {
        "id": "local-alertmanager",
        "type": "alertmanager-v2",
        "alertsApi": "http://127.0.0.1:9093/api/v2/alerts"
      }
    ]
  }
}
```

上述示例应与自己的其他字段放在同一个 JSON 对象中。修改后端端口时，同时设置 `frontend.apiBaseUrl` 和 `aiopsDemo.backendBaseUrl`。修改 MCP 端口时，同时设置 `clsMcpServer.port` 和 `mcp.clsSseUrl`。

Java 业务配置来自这两份 JSON。启动脚本将 CLS 凭据转换为官方 MCP 子进程需要的环境变量；前端只接收标题和 API 地址。配置修改后需重启相应服务，前端公共配置修改后需重启 Vite 或重新构建。

MCP 工具目录按连接缓存 60 秒，避免每条聊天消息重复初始化连接；保存、检查或删除连接会立即使缓存失效。缓存时长可通过 `mcp.catalogCacheSeconds` 调整，设为 `0` 关闭缓存。

MCP 连接页面中的超时适用于普通工具。`mcp.toolTimeoutSeconds` 可为慢工具设置独立超时下限，实际调用采用连接超时与工具下限中的较大值，最高 300 秒。默认 `TextToSearchLogQuery` 为 60 秒；它调用云端模型生成查询，15 秒可能不足。用户配置可覆盖此值：

```json
{
  "mcp": {
    "toolTimeoutSeconds": { "TextToSearchLogQuery": 60 }
  }
}
```

## 2. 一键启动

完成配置并启动 Docker 后执行：

macOS / Linux：

```bash
./scripts/start-local.sh
```

Windows 命令提示符或 PowerShell：

```bat
.\scripts\start-local.bat
```

启动器的实际顺序：

1. 读取两份 JSON，创建 `var/`。缺少 `node_modules/` 时执行 `npm ci`。
2. 检查本机 19530；未监听时启动 etcd、MinIO、Milvus、Attu 并等待容器健康。
3. 检查本机 9093；未监听时启动 Alertmanager 并等待健康。
4. 检查配置的 CLS MCP 端口；未监听时启动官方 MCP。
5. 检查配置的后端端口；未监听时执行 Maven 打包，再后台运行 jar。
6. 检查 5175；未监听时后台启动 Vite。最后分别等待后端和前端端口，最多各 60 秒。

Java、Vite、CLS MCP 在主机运行；Compose 运行 etcd、MinIO、Milvus、Attu、Alertmanager。启动器按端口监听情况复用服务，因此现有端口上的服务需要与配置一致。远程 Milvus、自定义告警服务或需要分别查看控制台时，使用下一节的手动启动方式。

启动器不创建本地 JSON，也不重启已监听的进程。修改代码或配置后，先停止受影响的进程再启动。端口可连接仅表示监听成功，依赖是否可用还需执行第 4 节的检查。

| 服务 | 默认地址 |
|---|---|
| 工作台 | <http://127.0.0.1:5175> |
| Java API | <http://127.0.0.1:8081> |
| 后端存活 / 就绪 | <http://127.0.0.1:8081/health> / <http://127.0.0.1:8081/ready> |
| CLS MCP SSE | <http://127.0.0.1:3000/sse> |
| Alertmanager | <http://127.0.0.1:9093> |
| Milvus SDK/gRPC | `localhost:19530` |
| Milvus 健康检查 | <http://127.0.0.1:9091/healthz> |
| Attu | <http://127.0.0.1:8001> |
| MinIO 控制台 | <http://127.0.0.1:9001> |

Milvus 的 19530 是 SDK/gRPC 端口。容器映射和镜像以 `infra/compose.yaml` 为准。Compose 使用文件中的固定镜像，不读取 JSON 的 `docker` 字段。

## 3. 分步启动

安装 Node 依赖：

```bash
npm ci
```

启动本地基础设施并等待就绪：

```bash
docker compose -f infra/compose.yaml up -d --wait etcd minio milvus attu alertmanager
```

已有可用 Milvus 时，可以只启动本地告警服务：

```bash
docker compose -f infra/compose.yaml up -d --wait alertmanager
```

启动 CLS MCP（已有对应服务时跳过）：

```bash
node scripts/start-mcp.mjs
```

该命令在后台启动 MCP，输出进程 PID，日志写入 `var/mcp.log`；它没有写入 MCP PID 文件。

在一个终端构建并运行后端：

```bash
mvn -q -DskipTests package
java -jar target/agent-java-0.1.0.jar
```

后端启动时自动执行 SQLite 版本化迁移，不需要单独启动数据库服务。默认从当前工作目录读取配置；从其他目录运行时可指定根目录：

```bash
java -Dagentjava.root=/path/to/agent_java -jar /path/to/agent_java/target/agent-java-0.1.0.jar
```

在另一个终端启动前端：

```bash
npm --workspace apps/frontend run dev -- --host 127.0.0.1 --port 5175 --strictPort
```

手动启动可将前端端口改为其他空闲端口。后端开发 CORS 允许 `http://localhost:<port>` 和 `http://127.0.0.1:<port>`。自动启动器固定使用 5175。

## 4. 检查服务与开始使用

以下接口位于后端根路径，无 `/api` 前缀，也不需要登录。修改过后端端口时替换 URL：

```bash
curl -i http://127.0.0.1:8081/health
curl -i http://127.0.0.1:8081/config/check
curl -i http://127.0.0.1:8081/ready
curl -i http://127.0.0.1:8081/health/mcp
curl -i http://127.0.0.1:8081/metrics
```

Windows PowerShell 可用 `curl.exe`，避免与 PowerShell 的命令别名混淆。

- `/health` 检查进程存活，不请求外部服务。
- `/config/check` 实时校验 JSON 并检查 SQLite、Milvus、Qwen 与 MCP；`/ready` 复用最近一次检查结果（默认缓存 30 秒）。成功为 HTTP 200，配置或依赖失败为 503。
- 检查响应中的 `data.dependencies`，每项均应为 `ok: true`。实时检查会真实请求模型与 MCP，耗时受外部服务影响；缓存期内 `/ready` 不再重复请求，需要立即复核时调用 `/config/check`。
- `/health/mcp` 初始化 MCP 并获取实际工具目录；`/metrics` 返回 JSON 请求统计。
- `/openapi.json` 提供接口文档。其他业务接口需要注册或登录后取得 Bearer token。

浏览器打开工作台后：

1. 注册自己的账号并登录。
2. 在“知识库”上传 Markdown/PDF，预览切分，发起索引并等待成功。
3. 在聊天中选择 Prompt 和 Skill，提问并查看工具记录、来源与记忆状态。
4. 在“MCP”中创建 SSE 连接，地址填 `http://127.0.0.1:3000/sse`，检查并启用。
5. 在“智能诊断”选择活动告警，填写日志主题、地域、时间范围和事故标识，启动诊断。
6. 查看执行过程、证据和报告；成功诊断会自动生成案例并安排知识索引，可在后续聊天中检索。

诊断历史按更新时间倒序分页，每页 50 条，可在历史列表底部加载更多；列表只返回摘要，完整报告和后台任务通过诊断详情与证据链接口获取。知识检索会跳过已删除或不可用的文档，并在聊天中提示跳过的来源数量。

诊断页在宽度 1440px 及以下采用“历史 + 报告”两栏，报告随内容自然展开、整页滚动；更宽屏保持三栏，报告右上角“展开阅读”可隐藏两侧面板通栏精读，“退出阅读”恢复，便于阅读长报告和宽表格。

右侧“执行与证据”按报告引用顺序展示证据结论（支持、无数据、失败），每条保留完整证据 ID 以便与报告对应；规划、工具调用与原始步骤默认折叠在“执行记录”中。工具返回会转换为“命中 N 条日志”“聚合结果为 0”“索引已开启”等摘要，原始数据仍保存在证据 payload，不在界面直接暴露。

CLS 查询的地域和主题优先使用问题中指定的 `Region`、`TopicId`，其次使用告警注释中的 `clsRegion`、`clsTopicId`，最后使用 `clsLogUpload` 配置。时间范围可填写 `From=毫秒时间戳 To=毫秒时间戳` 或两个 ISO 日期时间；不带时区的日期按北京时间解析。未指定时，告警诊断查询告警开始前 5 分钟至任务创建时间，普通诊断默认最近 15 分钟，也支持“最近2小时”等描述。查询参数在调用前校验，占位文字不会发送到 MCP。

没有匹配日志或外部调用失败时，任务仍标记失败，并保存包含失败原因、实际工具调用和已取得证据的分析报告，根因标记为未确认；失败任务不会自动生成案例。已有失败任务在后端启动时补齐缺失报告，可从诊断历史重新打开。修正查询范围或连接配置后可重新诊断。

基础配置中的 MCP 地址用于依赖检查；账号下用于聊天和诊断的连接需在页面中单独创建。首次启动不会自动导入知识、发布告警或写入 CLS 日志。

CLS 语法或参数类型错误会触发一次模型查询修正，并在剩余工具执行预算内重新调用；修正后的查询保留原始检索条件、主题、地域和时间范围。语法错误不会在 MCP 连接层重复发送相同参数。个别工具失败时，报告保留失败记录和分析限制；只将实际成功返回的数据关联为证据。工具调用和证据列表默认折叠，展开后可查看原始日志及 SQL 聚合结果的摘要。

## 5. 日志、停止与重启

| 文件 | 内容 |
|---|---|
| `var/backend.log`、`var/backend.pid` | 自动启动的 Java 后端日志与 PID |
| `var/frontend.log`、`var/frontend.pid` | 自动启动的 Vite 日志与 PID |
| `var/mcp.log` | CLS MCP 日志；PID 由启动命令输出 |
| `var/agent-java.db` | 默认业务数据库，可能同时存在 WAL/SHM 文件 |
| `target/agent-java-0.1.0.jar` | Maven 打包产物 |

macOS / Linux 查看日志与后台进程：

```bash
tail -f var/backend.log
ps -p "$(cat var/backend.pid)" -o pid,args
ps -p "$(cat var/frontend.pid)" -o pid,args
lsof -nP -iTCP:3000 -sTCP:LISTEN
```

核对进程确实属于本项目后，停止后端和前端：

```bash
kill "$(cat var/backend.pid)"
kill "$(cat var/frontend.pid)"
```

MCP 使用启动命令输出的 PID，或从端口查询结果中确认后停止。手动前台启动的服务使用 Ctrl+C。PID 文件可能残留，停止前应核对命令行；Windows 启动器写入的 PID 可能属于包装进程，应同时检查子进程。

Windows PowerShell 查看与停止进程：

```powershell
Get-Content .\var\backend.log -Tail 50
Get-NetTCPConnection -State Listen -LocalPort 8081,5175,3000 |
  Select-Object LocalPort,OwningProcess
# 先用 Get-Process -Id <PID> 核对，再停止所需服务：
Stop-Process -Id <PID>
```

后端运行期间先停止 Java，再重新打包或运行启动器，避免覆盖正在使用的 jar。仅改前端源代码时，Vite 会热更新；改前端公共配置需要重启 Vite。

停止 Compose 容器：

```bash
docker compose -f infra/compose.yaml down
```

此命令保留数据卷；数据库和向量数据在普通重启后继续保留。

## 6. 开发数据与外部验收

日志上传、开发告警和 SOP 导入是显式操作，步骤见 [日志与告警联调](docs/tutorials/real-log-and-alert.md)。这些命令使用人工构造的电商事故数据，上传目标是配置中的真实 CLS 主题。

macOS / Linux 或 Git Bash：

```bash
./scripts/fixtures.sh generate 30
./scripts/fixtures.sh upload 30
./scripts/fixtures.sh alerts
# 已填写 aiopsDemo.password 且后端运行时可执行：
./scripts/fixtures.sh seed
```

`generate` 写入 `var/fixtures/`；`upload` 上传日志；`alerts` 向 `http://127.0.0.1:9093/api/v2/alerts` 发布 10 条有效期约一小时的开发告警；`seed` 登录或注册演示账号，上传 10 套 SOP 并发起索引。

真实外部服务验收依次执行：

```bash
node scripts/acceptance/smoke.mjs http://127.0.0.1:8081
node scripts/acceptance/mcp.mjs
node scripts/acceptance/aiops.mjs
node scripts/acceptance/extended.mjs
node scripts/acceptance/final.mjs
```

先运行开发日志上传和告警发布，等待 CLS 索引可见后运行 `aiops.mjs`。`smoke.mjs` 创建独立验收账号并保存 `var/smoke-context.json`，后续脚本使用该账号；验收脚本会调用真实模型、写入测试业务数据并查询 CLS。

## 7. 检查与构建

完整检查（macOS / Linux 或 Git Bash）：

```bash
./scripts/check.sh
```

按模块执行：

```bash
mvn -q test
npm run contracts:typecheck
npm run contracts:test
npm run frontend:typecheck
npm run frontend:test
npm run frontend:build
npm run docs:build
docker compose -f infra/compose.yaml config --quiet
git diff --check
```

后端测试使用临时配置、SQLite 和外部依赖桩；真实云服务验收另行执行。前端产物位于 `apps/frontend/dist/`。开发启动器运行 Vite，Java jar 不内嵌前端静态资源。

接口契约调整后执行 `npm run openapi:export` 并重新打包后端。

启动文档站点：

```bash
npm run docs:dev -- --host 127.0.0.1 --port 5176
```

访问 <http://127.0.0.1:5176>。Windows 构建文档需要 `docs/openspec` 保持真实相对符号链接，准备方法见 [Windows 指南](docs/setup/windows.md)。

## 常见问题

| 现象 | 检查方法 |
|---|---|
| 启动报 JSON 文件缺失或无效 | 确认两份本地配置存在、JSON 语法正确，启动目录为仓库根目录 |
| Maven 编译失败 | 核对 `java -version` 与 `mvn -version` 使用的 JDK，确保不低于 17，检查依赖下载网络 |
| Docker 服务无法启动 | 先执行 `docker info`，查看 `docker compose -f infra/compose.yaml ps` 和相应容器日志 |
| 脚本返回但页面/API 内容不对 | 启动器复用了占用端口的服务；核对 5175、8081、19530、9093、3000 上的实际进程 |
| `/ready` 或 `/config/check` 返回 503 | 阅读 `data.configuration` / `data.dependencies`，核对模型权限、窗口、Milvus 地址与 MCP 服务 |
| 普通聊天可用，文档索引失败 | 核对 Embedding 模型权限、1024 维配置、Milvus 健康状态和任务错误 |
| 检索失败或 rerank 报错 | 核对 rerank 模型、地址与账号权限，检查索引状态及引用的文档是否属于当前账号 |
| 没有活动告警 | 检查 `prometheusAlerts.sources` 和源 API；开发告警会过期，按需重新发布 |
| 健康检查有 MCP 工具，聊天/诊断没有 | 在当前账号下创建、检查并启用 MCP 连接 |
| CLS 没有匹配日志 | 检查主题、地域、时间范围、查询条件以及日志索引是否已可见 |
| 修改配置没有生效 | 停止相应服务再启动；已有监听端口不会被启动器重启 |
| Windows 文档构建失败 | 检查相对符号链接和 Developer Mode，见 Windows 指南 |

## 仓库结构

```text
src/main/java/io/agentjava/    Java API、领域服务、外部服务及开发数据命令
src/main/resources/           SQL 迁移、OpenAPI、应用资源
src/test/java/io/agentjava/    后端测试
apps/frontend/               Vue 工作台与测试
packages/api-contracts/       HTTP、OpenAPI、错误及 SSE 契约
config/                      配置模板与本地配置
infra/                       Compose 与 Alertmanager 配置
scripts/                     启动、检查、联调与文档工具
docs/                        使用指南、架构与运维
openspec/                    功能规格与设计记录
var/                         本地数据库、日志与验收输出
target/                      Java 构建产物
```

[运行指南](docs/getting-started.md) · [系统架构](docs/architecture.md) · [功能索引](docs/coverage.md) · [运维](docs/operations-and-monitoring.md)

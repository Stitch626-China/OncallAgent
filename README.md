# OncallAgent

OncallAgent（Agent Java）是中文 AIOps 智能运维工作台。Spring Boot + AgentScope 提供聊天、知识库、MCP 工具与可恢复诊断，Vue 3 提供中文界面；SQLite 保存业务事实，Milvus 保存知识向量。

开发或改文档前先读 [AGENTS.md](AGENTS.md)，近期改动见[升级与优化记录](docs/changelog.md)。

## 文档

| 文档 | 内容 |
|---|---|
| [运行指南](docs/getting-started.md) | 配置、启动、就绪检查与构建 |
| [系统架构](docs/architecture.md) | 编排、持久化、存储与检索边界 |
| [功能索引](docs/coverage.md) | 功能、实现位置与验证入口 |
| [OpenSpec 使用说明](docs/openspec-workflow.md) | 变更、规格、归档流程与英文标识中文对照 |
| [运维与监控](docs/operations-and-monitoring.md) | 检查接口、日志、备份、事件清理与常见问题 |
| [日志与告警联调](docs/tutorials/real-log-and-alert.md) | 夹具、告警与真实 CLS 验收 |
| [升级与优化记录](docs/changelog.md) | 按日期的改动时间线 |
| [待改动](docs/backlog.md) | 已确认、尚未排期的优化项 |
| [功能设计记录](docs/changes/index.md) | OpenSpec 设计、规格与归档 |
| [开发约定](AGENTS.md) | 必读约束、开发规范与文档职责 |

## 功能

| 模块 | 能力 |
|---|---|
| 账号 | 注册、登录、注销、认证恢复、会话有效期与用户资源隔离 |
| 聊天 | 持久会话、ReAct 工具调用、SSE、工具审计、引用与反馈 |
| Prompt 与 Skill | Prompt 管理、SKILL.md 上传与按需加载 |
| 会话记忆 | 手动、每 30 轮、70% 上下文自动压缩，摘要与原始历史分开保存 |
| 知识库 | Markdown/PDF 上传、切分、去重、覆盖、删除、后台索引与重试 |
| 检索 | 1024 维 Embedding、Milvus/BM25L 并行召回、RRF 融合与 Qwen rerank |
| MCP | SSE/Streamable HTTP 连接、工具发现、检查、超时与重试 |
| 智能诊断 | 活跃告警、规划、工具执行、重规划、证据链、报告与案例 |
| 后台任务 | 持久队列、租约、心跳、恢复、取消、重试、事件回放与按用户清理 |
| 运行状态 | 存活、就绪、配置检查、请求指标与结构化日志 |

## 环境

JDK 17+、Maven 3.9+、Node.js 22 LTS、Docker Compose v2，以及可用的 Qwen API 与腾讯云 CLS 凭据。平台准备见 [macOS](docs/setup/macos.md)、[Linux](docs/setup/linux.md)、[Windows](docs/setup/windows.md)。

## 快速开始

1. 复制配置模板并填写 Qwen、CLS 等凭据，字段说明见[运行指南](docs/getting-started.md)：

```bash
cp config/project.template.json config/project.json
cp config/user.project.template.json config/user.project.json
```

Windows 命令提示符使用 `copy config\project.template.json config\project.json`。

2. 启动本地服务：

```bash
./scripts/start-local.sh
```

Windows 使用 `.\scripts\start-local.bat`。启动器按端口检查并启动容器、CLS MCP、后端与前端，不创建配置，也不重启已监听的服务。

3. 打开 <http://127.0.0.1:5175>，注册账号后使用。首次启动不会自动导入知识、发布告警或写入日志。

| 服务 | 地址 |
|---|---|
| 工作台 | <http://127.0.0.1:5175> |
| Java API | <http://127.0.0.1:8081> |
| 存活 / 就绪 | <http://127.0.0.1:8081/health> / <http://127.0.0.1:8081/ready> |
| CLS MCP | <http://127.0.0.1:3000/sse> |
| Alertmanager | <http://127.0.0.1:9093> |
| Milvus gRPC / 健康 | `localhost:19530` / <http://127.0.0.1:9091/healthz> |
| Attu / MinIO 控制台 | <http://127.0.0.1:8001> / <http://127.0.0.1:9001> |

## 检查与构建

```bash
mvn -q test
npm run contracts:typecheck
npm run contracts:test
npm run frontend:typecheck
npm run frontend:test
npm run frontend:build
npm run docs:build
./scripts/check.sh        # 完整检查（Bash）
```

GitHub Actions 在 push 与 PR 上执行同一套 `bash scripts/check.sh`，见 `.github/workflows/ci.yml`。

接口检查使用 `curl -i http://127.0.0.1:8081/health`、`/config/check`、`/ready`、`/health/mcp`、`/metrics`；`/openapi.json` 提供接口文档。详见[运维与监控](docs/operations-and-monitoring.md)。

## 目录结构

```text
src/main/java/io/agentjava/    Java API、领域服务与外部服务
src/main/resources/            SQL 迁移、OpenAPI 与资源
src/test/java/io/agentjava/    后端测试
apps/frontend/                 Vue 工作台与测试
packages/api-contracts/        HTTP、SSE 与错误契约
config/                        配置模板与本地配置
infra/                         Compose 与 Alertmanager 配置
scripts/                       启动、检查、联调与文档工具
docs/                          使用指南、架构、运维与变更记录
openspec/                      规格与设计记录
```

[运行指南](docs/getting-started.md) · [系统架构](docs/architecture.md) · [功能索引](docs/coverage.md) · [运维](docs/operations-and-monitoring.md) · [升级与优化记录](docs/changelog.md) · [开发约定](AGENTS.md)

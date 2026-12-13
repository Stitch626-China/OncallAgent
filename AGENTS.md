# AGENTS.md

本文件是项目的第一约定入口。修改代码、文档或配置前先读这里；与其他文档冲突时，以本文件的硬约束为准，并同步修正文档。

## 项目上下文

- 定位：中文 AIOps 智能运维工作台，覆盖聊天、知识库、MCP 工具与可恢复诊断。
- 栈：Java 17 / Maven / Spring Boot 3.5.7 / AgentScope 2.0.3；Vue 3 + TypeScript + Pinia。
- 存储：SQLite 是业务事实源，Milvus 是语义索引（1024 维）；官方 CLS MCP 提供日志查询工具。
- 配置只来自 `config/project.json` 与 `config/user.project.json` 深合并，不新增配置来源，不把密钥写入仓库。
- 路径：后端 `src/main/java/io/agentjava`，前端 `apps/frontend`，共享契约 `packages/api-contracts`，迁移 `src/main/resources/db/migration`，文档 `docs`。

## 硬约束

- 所有业务资源必须按 owner 隔离，跨用户访问直接拒绝。
- 单文档不超过 10MB；Embedding 每批不超过 10 条；向量维度固定 1024。
- 诊断最多 8 步、2 次重规划、1 次查询修正，工具只读白名单，不得放宽原始检索条件。
- 诊断证据链（steps / audit / evidence / report / checkpoint / case）永久保留，不自动过期；仅允许用户手动清理本人已结束任务的事件回放副本。
- 不改已执行的 SQL 迁移，结构变化追加 `Vn.sql`；接口变化同步 `packages/api-contracts` 与 `openapi.json`。

## 开发约定

- 代码注释、提交信息与文档使用中文。
- 小改动直接实现并验证，同时在 `docs/changelog.md` 最新日期追加一条；结构性功能走 OpenSpec（proposal / design / tasks / specs）并同步主规格。
- 不手改 `docs/changes` 与 `docs/.vitepress/wiki-sidebar.json`，它们由 `scripts/sync-wiki.mjs` 生成。
- README 只保留概览与快速开始，禁止写入实现细节、长篇配置与变更记录。
- 列表分页、批量查询，避免 N+1；前端保持现有设计令牌，避免嵌套滚动。
- 删除或弃用能力时标注“已移除”并清理无用文件，不保留死代码和过期说明。

## 验证

```bash
mvn -q test
npm run contracts:typecheck && npm run contracts:test
npm run frontend:typecheck && npm run frontend:test && npm run frontend:build
npm run docs:build
./scripts/check.sh        # 完整检查（Bash）
```

提交前执行 `git diff --check`，确认工作区只包含本次改动。GitHub Actions 的 `.github/workflows/ci.yml` 在 push、PR 与手动触发时执行 `bash scripts/check.sh`。

## 文档职责

| 文档 | 职责 |
|---|---|
| `README.md` | 定位、功能概览、快速开始与文档导航 |
| `docs/getting-started.md` | 配置、启动、就绪检查 |
| `docs/architecture.md` | 编排、持久化、存储与检索边界 |
| `docs/coverage.md` | 功能与实现位置、验证入口 |
| `docs/operations-and-monitoring.md` | 日志、备份、清理与常见问题 |
| `docs/tutorials/real-log-and-alert.md` | 夹具、告警与真实 CLS 联调 |
| `docs/changelog.md` | 按日期的升级与优化时间线 |
| `docs/backlog.md` | 已确认、尚未排期的待改动与优化项 |
| `docs/openspec-workflow.md` | OpenSpec 术语中文对照、日常命令与写作要求 |
| `docs/changes/` + `openspec/` | 正式设计与规格，唯一事实源 |
| `AGENTS.md` | 必读约束、开发规范与文档职责 |

## 不提交

`config/project.json`、`config/user.project.json`、`var/`、`target/`、`refs/`、个人笔记与临时文件。

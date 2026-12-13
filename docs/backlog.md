# 待改动与优化清单

记录已确认存在、尚未排期的优化项。确认日期：2026-12-11；2026-12-13 补充文档生成链路与 OpenSpec 治理项。本清单只做记录，不代表已批准实现；结构性改动仍需按仓库根目录的 `AGENTS.md` 走 OpenSpec。

## 优先级

| 优先级 | 项目 | 核对结论 |
|---|---|---|
| 高 | 诊断/案例删除或归档 | 入口缺失；直接删除与“证据链永久保留”冲突，需先定产品语义 |
| 高 | 后端异常日志 | 路由与全局异常处理均未记录异常类型，线上只能靠 path/status 定位 |
| 中 | DiagnosisService 报告落库去重 | 失败报告与成功报告各写一遍报告及关联，可抽取且行为不变 |
| 中 | 单知识库参数收敛 | 契约与工具 schema 仍暴露 `knowledgeBaseIds`，服务端只接受 `kb_<owner>` |
| 中 | 前端传输层统一 | `authClient.ts` 与 `apiClient.ts` 两套请求、错误与 envelope 解析逻辑 |
| 低 | BackendTest 拆分与迁移扫描 | 单文件 1283 行；迁移循环硬编码 `i <= 4` |
| 高 | 文档生成链路回归防护 | include 曾静默失效（页面只有标题）；已修复并加断言，CI 已接入 |
| 高 | 多能力设计记录标题 | 标题取首个 delta 规格的首条需求名，p28 页面显示“诊断历史归档过滤”而非变更主题 |
| 中 | OpenSpec 中文使用说明 | 已新增 `docs/openspec-workflow.md`，后续需随流程变化同步 |
| 低 | OpenSpec Purpose 过短 | `openspec validate --specs` 有 8 条 purpose 警告 |
| 低 | 仓库卫生 | 根目录仍有未跟踪个人笔记与临时 HTML |

## 1. 诊断/案例删除或归档

**确认存在**

- `ApiController` 的诊断路由只有创建、列表、详情、证据链和 SSE；`diagnostic-cases` 只有 GET，没有 DELETE。
- `DiagnosisService` 没有删除方法；前端 `aiopsClient.ts` 只有 `listDiagnosticCases`，没有删除调用。
- 级联范围比 step/evidence/report/audit 更大：还需要处理 `checkpoint`、`report_evidence`、`diagnostic_state`、自动生成的 `case`，以及案例派生的知识文档、索引任务、chunks 和 Milvus 向量；后台任务与事件按 `resource_id=task` 关联。
- `Store.delete()` 只删除单条资源，`children()` 只按 parent 删除资源；删除任务行还会影响 `jobs.resource()` 与诊断历史。
- 现有硬约束要求证据链永久保留，与 DELETE 语义直接冲突。

**建议**

- 优先“归档”：增加 `archivedAt` 或状态字段，列表默认过滤，详情仍可打开；不改证据保留策略。
- 若要 DELETE：先明确“删除诊断是否允许删除证据”，更新 AGENTS 硬约束，再设计级联顺序（取消/删除任务与事件 → 删除案例派生文档、索引与向量 → 删除资源子表 → 删除诊断）。
- 属于结构性功能，走 OpenSpec。

## 2. DiagnosisService 拆分

**确认存在**

- 文件共 862 行；`run()` 位于 327–784 行，约 458 行。
- 成功报告 731–762 行与 `failureReport()` 232–240 行都重复“创建 report + 逐条创建 report_evidence”。
- 当前没有 `saveReport()` / `linkEvidence()`。

**建议**

- 抽取 `saveReport(owner, task, reportData, evidenceIds)` 与 `linkEvidence(owner, task, reportId, evidenceIds)`，成功/失败共用；行为不变，先补回归测试。

## 3. 前端传输层统一

**确认存在**

- `authClient.ts` 自带 `request()`、`AuthClientError` 和 `parseApiError()`；`api/apiClient.ts` 另有 `createApiClient()`、`ApiClientError`、`readApiError()` / `readResponseEnvelope()`。
- 两处都做 envelope 校验，但错误类型和字段不一致（`AuthClientError` 没有 `status`）。
- auth store 使用 `AuthClientError`；聊天、知识库、AIOps 与 SSE 使用 `ApiClientError`。

**建议**

- 以 `apiClient` 为基础，让 auth 复用同一请求函数与错误类型；保留 token 持久化钩子；先补 auth 失败分支测试。

## 4. ApiController 异常日志

**确认存在**

- `ApiController.route()` 的三个 catch 都只写响应，不记录异常；`ApiErrorAdvice` 同样不记录。
- `RequestFilter` 会记录 `requestId`、path、status 与 duration，但没有异常类型或安全消息，因此线上能定位请求，无法定位异常。
- 需要避免把 query、token、工具参数写入日志。

**建议**

- 在 catch 中使用结构化日志记录 `requestId`、path、status、异常类名与脱敏后的 message；区分 `ApiException`、`IllegalArgumentException` 与未知异常；业务异常用 info/warn，未知异常用 error。

## 5. BackendTest 拆分与迁移扫描

**确认存在**

- `BackendTest.java` 共 1283 行、38 个测试方法，最近一次执行 58 个用例（不是 53）。
- `Store.java` 第 32 行迁移循环为 `for (int i = 1; i <= 4; i++)`；新增 `V5.sql` 必须改代码，否则不会执行。

**建议**

- 按 auth / knowledge / aiops / jobs / api 拆成多个测试类，共享基类保留 `@TempDir` 与 setup。
- 迁移改为读取 classpath 下 `db/migration/V*.sql` 并排序；注意 jar 内目录枚举，可用资源清单或显式列表，至少避免漏执行。

## 6. 单知识库伪多库参数

**确认存在**

- `KnowledgeService.scope()` 只接受 `kb_<owner>`；`GET /knowledge-bases` 固定返回一个个人知识库。
- 共享契约 `KnowledgeRetrievalFilters.knowledgeBaseIds` 仍存在；`ChatService` 的 `knowledge_retrieval` 工具 schema 也暴露 `knowledgeBaseIds`。
- 传入其他知识库 ID 会在 `scope()` 抛 `AUTH_FORBIDDEN`。

**建议**

- 二选一：删除 `knowledgeBaseIds`（同步契约、工具 schema、OpenAPI 与测试），或在契约与文档中标注“仅支持当前用户单库”。删除更符合当前实现，但属于接口变化，需同步契约。

## 7. 文档生成链路（已处置，保留回归项）

**确认存在**

- `docs/openspec` 曾被 Git 跟踪为普通文件（内容 `../openspec`），`sync-wiki` 生成的 include 指向 `docs/openspec/...`；VitePress 未报错，构建产物的设计页面只有“功能概述 / 设计 / 实现检查”标题，搜不到 proposal 正文。
- `checkSymlink()` 要求 `docs/openspec` 是真实相对符号链接；Windows 未启用 Developer Mode 或无管理员权限时无法满足。
- 主规格为 CRLF、归档 delta 规格为 LF，逐字比较会把已同步的变更误报为未同步。

**处置（2026-12-13）**

- 生成器直接读取仓库根 `openspec`，页面 include 上溯 4 级；删除符号链接校验与 `docs/openspec` 占位文件。
- 比较主规格与 delta 需求前统一 `CRLF -> LF`。
- `scripts/check.sh` 增加生成物漂移检查（重导出 OpenAPI 与 wiki 后文件哈希不变）和构建断言（每个设计页面必须含 `id="why"`）。

**持续集成（2026-12-13 已补）**

- `.github/workflows/ci.yml` 在 push、pull_request 与手动触发时执行 `bash scripts/check.sh`，覆盖生成物漂移与正文断言。

**验证**

`npm run wiki:sync`、`npm run docs:build`、`grep id="why" docs/.vitepress/dist/changes/*/*/index.html`、`bash scripts/check.sh`。

## 8. 多能力设计记录标题

**确认存在**

- `sync-wiki` 以第一个 delta 规格的第一条需求名作为页面标题。单能力变更可读，多能力变更会以偏概全：p28 归档页标题为“诊断历史归档过滤”，但变更同时覆盖诊断、案例与前端。

**建议**

- 在 `.openspec.yaml` 增加可选 `title` 供生成器优先使用（需确认 OpenSpec 允许扩展元数据），或从 proposal 的结构化标题读取；同步 `docs/changes/index.md` 与侧栏。

**验证**

`npm run wiki:sync` 后检查生成页 frontmatter 与 `docs/changes/index.md`。

## 9. OpenSpec 中文使用说明（已新增）

- 新增 `docs/openspec-workflow.md`，解释 capability / change / delta / archive 等英文标识，并给出中文标注的日常命令。
- 仍待办：流程变化时同步维护；在 README 文档导航补链。

## 10. OpenSpec Purpose 过短

**确认存在**

- `npx openspec validate --specs` 28 个规格通过，但 8 个提示 `Purpose section is too brief`，包含 p28。

**建议**

- 每个规格补 2-3 句 Purpose，说明能力边界与不覆盖范围；只改规格文本，不动行为。

**验证**

`OPENSPEC_TELEMETRY=0 npx openspec validate --specs` 无该项警告。

## 11. 仓库卫生

**确认存在**

- 根目录存在未跟踪的 `agent-java-rewrite-and-sqlite-notes-2026-11-03.md` 与 `architecture-overview.html`。

**建议**

- 移入个人目录或删除；若确需保留参考，放入 `docs/related-projects.md` 的链接，而不是仓库根目录。

# 待改动与优化清单

记录已确认存在、尚未排期的优化项。确认日期：2026-12-11；2026-12-15 复核，异常日志、报告落库去重与设计记录标题已处理；2026-12-18 复核原 P3 并拆分为 `vectorRank` 空洞与词法截断漏召回两项。本清单只做记录，不代表已批准实现；结构性改动仍需按仓库根目录的 `AGENTS.md` 走 OpenSpec。

## 优先级

| 优先级 | 项目 | 核对结论 |
|---|---|---|
| 中 | 单知识库参数收敛 | 契约与工具 schema 仍暴露 `knowledgeBaseIds`，服务端只接受 `kb_<owner>` |
| 中 | 前端传输层统一 | `authClient.ts` 与 `apiClient.ts` 两套请求、错误与 envelope 解析逻辑 |
| 低 | BackendTest 拆分 | 单文件 1559 行；迁移扫描已于 2026-12-17 落地 |
| 低 | 向量路径 vectorRank 空洞 | metadata/documentIds 过滤跳过命中后，`vectorRank` 与 RRF 权重保留过滤前下标 |
| 低 | 词法路径 metadata 过滤漏召回 | 先取 FTS 前 50 再过滤，50 名之后满足条件的命中被截断，名次重排为 1..N |
| 高 | 文档生成链路回归防护 | 已修复并加断言，CI 已接入 |
| 中 | OpenSpec 中文使用说明 | 已新增 `docs/openspec-workflow.md`，后续需随流程变化同步 |

## 1. 前端传输层统一

**确认存在**

- `authClient.ts` 自带 `request()`、`AuthClientError` 和 `parseApiError()`；`api/apiClient.ts` 另有 `createApiClient()`、`ApiClientError`、`readApiError()` / `readResponseEnvelope()`。
- 两处都做 envelope 校验，但错误类型和字段不一致（`AuthClientError` 没有 `status`）。
- auth store 使用 `AuthClientError`；聊天、知识库、AIOps 与 SSE 使用 `ApiClientError`。

**建议**

- 以 `apiClient` 为基础，让 auth 复用同一请求函数与错误类型；保留 token 持久化钩子；先补 auth 失败分支测试。

## 2. BackendTest 拆分

**确认存在**

- `BackendTest.java` 共 1559 行，覆盖 auth、knowledge、aiops、jobs 与 api。

**建议**

- 按 auth / knowledge / aiops / jobs / api 拆成多个测试类，共享基类保留 `@TempDir` 与 setup。

**处置（2026-12-17）**

- 迁移加载已改为扫描 `classpath*:db/migration/V*.sql` 并按版本号升序执行，删除硬编码 `i <= 4`；语句切分支持触发器 `BEGIN ... END`，新增迁移无需改代码。

## 3. 单知识库伪多库参数

**确认存在**

- `KnowledgeService.scope()` 只接受 `kb_<owner>`；`GET /knowledge-bases` 固定返回一个个人知识库。
- 共享契约 `KnowledgeRetrievalFilters.knowledgeBaseIds` 仍存在；`ChatService` 的 `knowledge_retrieval` 工具 schema 也暴露 `knowledgeBaseIds`。
- 传入其他知识库 ID 会在 `scope()` 抛 `AUTH_FORBIDDEN`。

**建议**

- 二选一：删除 `knowledgeBaseIds`（同步契约、工具 schema、OpenAPI 与测试），或在契约与文档中标注“仅支持当前用户单库”。删除更符合当前实现，但属于接口变化，需同步契约。

## 4. 文档生成链路（已处置，保留回归项）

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

## 5. OpenSpec 中文使用说明（已新增）

- 新增 `docs/openspec-workflow.md`，解释 capability / change / delta / archive 等英文标识，并给出中文标注的日常命令。
- 仍待办：流程变化时同步维护。

## 6. 向量路径 metadata 过滤后 vectorRank 空洞（原 P3）

**确认存在（2026-12-18 复核）**

- `retrieveWithSkipped` 向量循环（`KnowledgeService` 386-404 行）按向量结果下标 `i` 赋值 `vectorRank = i + 1` 与 RRF 权重 `1/(60+i+1)`；命中因 metadata 过滤、documentIds 不匹配或分片不存在被 `continue` 跳过时，后续命中保留原始下标，`vectorRank` 出现空洞（如 2、5）。
- 原记录“`bm25Rank` 沿用过滤前名次、出现空洞”复核后不成立：`KnowledgeService.lexical` 先按 metadata 过滤，`retrieveWithSkipped` 再按过滤后列表下标赋值 `bm25Rank`，名次连续为 1..N；`KnowledgeLexicalTest#filtersTopKAndRrfContractStayStable` 断言过滤后首条 `bm25Rank=1`、`rrfScore=1/61`。

**建议**

- 向量路径在过滤后按保留候选重新编号 1..N，RRF 权重同步按新名次计算；或明确保留索引真实名次并在规格中写明。
- 涉及 RRF 权重与既有测试断言，改动需按 OpenSpec 走增量规格。

**验证**

`mvn -q test`（`KnowledgeLexicalTest`），人工核对带 metadata 过滤时的 `vectorRank` 与 `rrfScore`。

## 7. 词法路径 metadata 过滤前 50 截断漏召回（原 P3）

**确认存在（2026-12-18 复核）**

- `KnowledgeService.lexical` 在 metadata 非空时 `limit = 50`，先按 `bm25()` 取 FTS 前 50 名，再在内存按 metadata 过滤并截到 20 条；过滤选择性高时会漏掉索引排名 50 之后但满足过滤条件的命中，返回候选可能少于 20。
- 过滤后 `bm25Rank` 被重排为 1..N，RRF 权重按重排名次计算，不再代表分片在词法索引中的真实名次。

**建议**

- 明确取舍：若保留过滤后重排，需要扩大或去除 50 候选截断（例如把 metadata 条件下推到 SQL，或分批取候选直到凑满 20）；若保留索引真实名次，则不要重排为 1..N，并记录截断风险。
- 涉及 RRF 权重与既有测试断言，改动需按 OpenSpec 走增量规格。

**验证**

`mvn -q test`（`KnowledgeLexicalTest`），构造 FTS 前 50 名之外才满足 metadata 条件的分片验证召回。

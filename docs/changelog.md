# 升级与优化记录

按时间倒序记录每次交付的升级与优化，便于回溯“改了什么、影响哪里、如何验证”。结构性功能变更仍以[功能设计记录](/changes/)（openspec）为准，本页只做时间线索引，不替代设计文档。

维护约定：

- 每次功能、优化或修复提交后，在最新日期下追加一条；同一天的多个提交按主题归并，保留提交短哈希。
- 每条至少写清改动内容、影响面（接口 / 配置 / 数据 / 界面）和验证入口。
- 删除或弃用的能力标注“已移除”并说明替代路径，不保留无用的旧说明。
- 涉及接口契约或数据库结构变化时，同步更新 README、共享契约与迁移文件。

## 2026-12-20

### 新增 MIT 许可证

- 新增根目录 `LICENSE`（MIT，Copyright (c) 2026 Stitch626-China）。
- 影响：仅许可证文件与文档记录；代码、接口与配置不变。
- 验证入口：`git diff --check`。

### 修复 CI 缺少本地配置模板导致前端构建失败

- `.github/workflows/ci.yml` 在完整检查前从 `config/*.template.json` 复制生成被忽略的 `config/project.json` 与 `config/user.project.json`，避免 `vite build` 读取配置时因文件不存在失败。
- 影响：仅 CI 工作流；本地配置、仓库内容与接口不变。
- 验证入口：GitHub Actions `CI` 工作流执行 `bash scripts/check.sh`。

## 2026-12-19

### 文档清理与忽略规则完善

- 已移除 `docs/related-projects.md` 与文档首页入口链接；该文件不再随仓库发布。
- `.gitignore` 补充 `.codex/` 与 `scripts/implementation-plan.json`，避免本地开发工具与计划文件被误提交。
- 影响：仅文档与忽略规则；接口、配置与代码不变。
- 验证入口：`npm run docs:build`、`git diff --check`。

### 升级 cls-mcp-server 至 1.4.0

- 将 `cls-mcp-server` 从 1.0.4 升级到 1.4.0（`engines.node` 改为 `>=20`，消除 Node 24 的 `EBADENGINE` 警告），同步更新 `package-lock.json` 与 `config/project.template.json` 的 `docker.clsMcpServerVersion`。
- 1.4.0 移除 `GetTopicInfoByName`，新增 `DescribeTopics`、`DescribeLogsets`；`DiagnosisService` 诊断前置工具白名单同步替换为 `DescribeTopics` 与 `DescribeLogsets`。
- `TextToSearchLogQuery` 新增可选 `SessionId`，新增可选 `MCP_AUTH_TOKEN`（未设置时启动日志会输出未鉴权提示）。
- 影响：仅 MCP 依赖、诊断前置工具白名单与配置模板；接口契约、数据库与前端不变。
- 验证入口：`mvn -q test`、MCP 启动与工具清单检查、`git diff --check`。

### 修复可自动处理的 npm audit 漏洞

- 执行 `npm audit fix`（未使用 `--force`），更新 26 个传递依赖并同步 `package-lock.json`；漏洞总数由 29 降至 20（critical 5→3、high 10→4、moderate 14→13）。
- 剩余需单独处理：`vitest`/`vite`/`tinypool`（需主版本升级）、`dompurify`（精确锁定需手动升至 3.5.1）、`@fission-ai/openspec` 传递的 `tar`、以及上游暂无修复的 `uuid` 等。
- 影响：仅锁文件与依赖版本；接口、配置与源码不变。
- 验证入口：`npm run frontend:typecheck`、`npm run frontend:test`、`npm run frontend:build`、`npm run docs:build`、`mvn -q test`。

### 手动升级 dompurify 至 3.5.1

- 将前端 `dompurify` 由 3.2.6 升至 3.5.1，修复 Markdown 清洗相关的 XSS 公告；`npm audit` 剩余 19 项（critical 3、high 3、moderate 13）。
- 影响：仅前端运行时依赖版本；接口、配置与界面不变。
- 验证入口：`npm --workspace apps/frontend run test -- tests/markdownContent.test.ts`。

### 升级 vitest 至 4.1.12

- 将 `apps/frontend` 与 `packages/api-contracts` 的 `vitest` 由 `^2.1.0` 升至 `^4.1.12`，移除旧嵌套 `vite@5.4.21`、`tinypool` 与旧 `@vitest/mocker`；`npm audit` 剩余 15 项（critical 1、high 3、moderate 11），剩余 critical 为 `vitepress` 内嵌的 `vite@5.4.21`（仅文档构建）。
- 影响：仅开发/测试依赖与锁文件；接口、配置与生产代码不变。
- 验证入口：`npm run contracts:typecheck`、`npm run contracts:test`、`npm run frontend:typecheck`、`npm run frontend:test`、`npm run frontend:build`、`npm run docs:build`。

### 前端测试依赖归类调整

- 将 `@vue/test-utils`、`jsdom` 从 `apps/frontend` 的 `dependencies` 移至 `devDependencies`；两者仅在 `tests/` 中使用，不进入生产依赖。
- `npm audit --omit=dev` 由 7 项降至 3 项（剩余为 `cls-mcp-server` → `tencentcloud-sdk-nodejs-common` → `uuid` 的 moderate）；总审计数仍为 15 项。
- 影响：仅依赖归类与锁文件；接口、配置与源码不变。
- 验证入口：`npm run frontend:typecheck`、`npm run frontend:test`、`npm run frontend:build`。

## 2026-12-18

### 文档生成回归防护与 OpenSpec 说明同步

- `scripts/sync-wiki.mjs` 增加命名校验：活跃变更目录须字母开头（避免日期前缀导致 OpenSpec CLI 报 `Invalid change name`），归档目录须为 `YYYY-MM-DD-<英文名>` 单日期前缀，防止重复日期归档与命名漂移。
- 更新 `docs/openspec-workflow.md`：修正活跃/归档目录命名与归档日期规则，补充 `.openspec.yaml` 可选 `title`、归档后同步 Wiki、`wiki:audit` 与最新归档 delta 正文校验说明。
- 影响：仅文档生成脚本校验与流程说明；生成物、接口、配置与生产代码不变。
- 验证入口：`npm run wiki:sync`、`npm run wiki:audit`、`npm run docs:build`、`bash scripts/check.sh`。

### 后端集成测试拆分

- 将 `BackendTest` 拆分为共享基类 `BackendTestSupport`（保留 `@TempDir`、配置/SQLite/服务/MockMvc 装配与 `await`）与六个模块测试类：`BackendAuthTest`、`BackendKnowledgeTest`、`BackendChatTest`、`BackendAiopsTest`、`BackendJobsTest`、`BackendApiTest`。
- 保持原有 64 个后端集成测试用例与行为不变；`BackendTest.java` 已移除。
- 影响：仅测试代码结构；生产代码、接口、配置与数据不变。
- 验证入口：`mvn -q test`、`bash scripts/check.sh`。

### 词法 metadata 过滤下推

- `KnowledgeService.lexical` 将 metadata 过滤下推到 FTS5 SQL（`json_each` 按键、JSON 类型与值精确匹配），过滤后再按 `bm25()` 取前 20，消除 metadata 非空时先取前 50 再内存过滤导致的 50 名之后漏召回。
- 去掉 metadata 非空时的 50 条预取分支；字符串、整数/浮点与布尔值均下推，Java 侧 `matchesMetadata` 保留兜底，非标量过滤值仍回退旧预取路径；短查询内存 BM25L 回退、`documentIds`、RRF/rerank/响应字段不变。
- 影响：仅带 metadata 过滤的词法检索候选与 `bm25Rank`/`rrfScore` 修正；接口契约、数据库与前端不变。
- 验证入口：`mvn -q test`（`KnowledgeLexicalTest#metadataFilterFindsMatchesBeyondLegacyLimit`）、`bash scripts/check.sh`。

### 向量过滤后名次连续

- `KnowledgeService.retrieveWithSkipped` 向量融合改为过滤后按保留候选重新编号 `vectorRank` 1..N，并按新名次计算向量 RRF 权重 `1/(60+vectorRank)`；不再沿用 Milvus 原始下标，消除 metadata/documentIds/不存在分片过滤后的名次空洞。
- 同步 P31 能力规格与 P12 混合检索规格；`vectorScore`、候选上限、rerank、topK 与响应字段不变。
- 影响：仅过滤场景下 `vectorRank` 与 `rrfScore` 数值修正；接口契约、数据库与前端不变。
- 验证入口：`mvn -q test`（`KnowledgeLexicalTest#vectorRankIsContinuousAfterFiltering`）、`bash scripts/check.sh`。

### 前端认证传输层统一

- `authClient` 改用共享 `createApiClient`，统一成功 envelope 解包与 `ApiClientError` 错误类型；移除重复的 `AuthClientError` 与 `parseApiError`。
- 保留 `storage` 注入与登录/注册写入 token、登出移除 token 的持久化钩子，认证失败时不写入 token；补充认证失败与畸形响应测试。
- 影响：前端请求与错误处理内部实现；接口契约与界面不变。
- 验证入口：`npm run frontend:typecheck`、`npm run frontend:test`、`npm run frontend:build`、`bash scripts/check.sh`。

### 单知识库检索参数收敛

- 已移除 `KnowledgeRetrievalFilters.knowledgeBaseIds` 与 `knowledge_retrieval` 工具 schema 中的 `knowledgeBaseIds`；服务端仅保留当前用户个人知识库 `kb_<owner>` 检索，不再校验该过滤字段。
- 同步共享契约、OpenAPI 与测试：`KnowledgeRetrievalFilters` 只保留 `documentIds` 与 `metadata`。
- 影响：共享契约与工具 schema 接口变化；前端未使用该字段，无界面变化；旧请求携带该字段会被忽略，检索仍限定在本人知识库。
- 验证入口：`npm run contracts:typecheck`、`npm run contracts:test`、`npm run openapi:export`、`mvn -q test`、`bash scripts/check.sh`。

### 词法召回同分排序确定性

- 词法 `MATCH` 查询在 `bm25()` 之后追加 `c.id` 次级排序，避免同分分片在不同次检索间 `bm25Rank` 抖动，保证 RRF 权重可复现。
- 影响：仅词法候选顺序；接口、响应字段与索引结构不变。
- 验证入口：`mvn -q test`（`KnowledgeLexicalTest#equalScoresRankByIdDeterministically`）。

### P30 规格收敛短查询回退范围

- 主规格 `P30 检索走词法索引` 的"不全量加载"由无条件承诺收敛为条件承诺：仅对包含至少一个 ≥3 字符短语的查询生效；无有效短语的查询显式走内存 BM25L 回退，允许读取当前用户当前知识库全部分片。
- 场景由"任意一次检索"改为"索引路径不全量加载"，并新增"短查询回退例外"场景；`docs/architecture.md` 同步说明两条读取路径。
- 影响：仅 OpenSpec 规格、设计记录与架构文档措辞；代码、数据库、接口契约与前端不变。
- 验证入口：`openspec validate --all`、`npm run wiki:sync`、`npm run docs:build`。

## 2026-12-17

### FTS5 trigram 词法索引

- 新增 `V5.sql`：`knowledge_chunks_fts` 外部内容表（`tokenize='trigram'`）、`AFTER INSERT` / `AFTER DELETE` 触发器与存量 `rebuild`。
- `KnowledgeService` 词法召回改为单条 `MATCH` + `JOIN knowledge_chunks` 查询，在数据库内过滤 `owner/kb/document_id`，不再全量加载当前用户分片正文；查询按汉字/字母数字片段提取长度不小于 3 的短语并以隐式 AND 组合，不足 3 字符时回退内存 BM25L。
- 检索响应字段、RRF k=60、rerank 与 topK 上限保持不变；带 metadata 过滤时词法候选取 50 后再过滤。
- 影响：数据库新增词法索引表与触发器（迁移版本 5），检索内部实现与中文子串匹配语义变化；接口契约、OpenAPI 与前端不变。
- 验证入口：`mvn -q test`（`StoreMigrationTest`、`KnowledgeLexicalTest`）、`bash scripts/check.sh`。

### 迁移执行器改为扫描式加载

- `Store` 迁移改为扫描 `classpath*:db/migration/V*.sql`，按文件名版本号升序执行，仍以 `schema_migrations` 判定是否已应用；删除硬编码 `i <= 4`，新增 `Vn.sql` 不再需要改 Java 代码，重复版本号在启动时直接报错。
- 迁移语句切分支持触发器 `BEGIN ... END` 复合语句，函数体内部的语句不再被分号拆开。
- 影响：仅数据库迁移加载方式，接口、配置与数据结构不变；已应用版本不会重复执行。
- 验证入口：`mvn -q test`（含新增 `StoreMigrationTest`）、`bash scripts/check.sh`。

## 2026-12-15

### 接口异常日志与设计记录标题

- 新增 `ApiFailureLog`：`ApiController` 与 `ApiErrorAdvice` 记录 `requestId`、path、status、异常类、代码位置与脱敏消息；业务异常用 warn，未知异常用 error，不写入请求体或凭据。
- `sync-wiki` 支持 `.openspec.yaml` 可选 `title`，p28 / p29 归档页标题改为“诊断与案例归档”“诊断软删除”。
- 抽取 `DiagnosisService.saveReport()`，成功与失败报告共用报告落库与证据关联逻辑，行为不变。
- 影响：后端异常日志、设计记录生成与报告落库内部结构；接口契约与用户行为不变。
- 验证入口：`mvn -q test`、`npm run wiki:sync`、`npm run docs:build`、`bash scripts/check.sh`。

## 2026-12-13

### 诊断与案例归档

- 诊断与自动案例增加可逆 `archivedAt` 归档：仅终态诊断可归档，归档/取消归档同步两者；证据链、任务、事件、知识文档与向量保持不变。
- 诊断历史与案例库默认隐藏归档项，支持 `includeArchived=true` 查看；新增 `POST /aiops/diagnostics/{id}:archive` 与 `:unarchive`。
- 归档不修改 `updatedAt`，重复操作幂等；无数据库迁移，`archivedAt` 存于资源 JSON。
- 影响：`DiagnosisService`、`Store`、`ApiController`、共享契约与 OpenAPI、AIOps 前端与测试。
- 验证入口：`mvn -q clean test`、`npm run contracts:test`、`npm run frontend:test`、`npm run docs:build`。

### 设计文档链路修复与 OpenSpec 中文说明

- 修复设计记录页面只有标题、没有正文：删除被 Git 跟踪为普通文件的 `docs/openspec`，`scripts/sync-wiki.mjs` 改为直接读取仓库根 `openspec`，include 相对路径上溯 4 级。
- 移除符号链接校验，主规格与 delta 规格比较前统一 CRLF/LF，避免 Windows 环境与跨平台换行误报。
- `scripts/check.sh` 增加生成物漂移检查（重导出 OpenAPI 与 wiki 后文件哈希不变）和构建断言（每个设计页面必须含 `id="why"`）。
- 新增[OpenSpec 使用说明](/openspec-workflow)，给出 change / capability / delta / archive 等英文标识的中文对照、日常命令与写作要求；README、文档首页、侧栏与 AGENTS 文档职责同步挂链。
- 影响：仅文档、生成脚本与检查脚本，无接口、配置与数据变化。
- 验证入口：`npm run wiki:sync`、`npm run docs:build`、`bash scripts/check.sh`。

### 最小持续集成

- 新增 `.github/workflows/ci.yml`：`push`、`pull_request` 与手动触发，安装 JDK 17、Node.js 22 后执行 `bash scripts/check.sh`。
- 复用同一脚本，覆盖后端测试、契约校验、前端测试与构建、OpenSpec 校验、OpenAPI/wiki 生成物漂移、文档构建、Compose 配置与 `git diff --check`。
- 影响：仅 CI 配置，无代码、接口与数据变化。
- 验证入口：GitHub Actions 的 CI 工作流。

### 检查脚本可移植性与 CI 收敛

- `scripts/check.sh` 的生成物快照改用 Node 计算 SHA-256，兼容 macOS 与 Linux，不再依赖 `sort -z` 与 `sha256sum`。
- 新增 `.gitattributes`，固定 `.sh` 与 `.yml` 为 LF，避免 Windows CRLF 检出导致 Bash 脚本和工作流解析失败。
- CI 增加 `concurrency`，同一分支重复推送时自动取消旧运行。
- 复核 backlog：p28 归档已交付，删除语义仍待定；`openspec validate --specs` 当前无 Purpose 警告，移除过期条目。
- 影响：仅检查脚本、CI 配置与文档，无业务代码变化。
- 验证入口：`bash -n scripts/check.sh`、`npm run docs:build`、`bash scripts/check.sh`。

### 诊断软删除

- 新增 `DELETE /aiops/diagnostics/{id}`：仅本人终态诊断可删，写入 `deletedAt` 后诊断与自动案例从历史、归档视图、案例库、详情与证据链中消失。
- 不删除 `steps / audit / evidence / report / report_evidence / checkpoint / case`、后台任务与事件，也不停用案例派生知识文档、索引与向量；“证据链永久保留”硬约束不变。
- 运行中删除返回 `BUSINESS_CONFLICT`，跨用户返回 `AUTH_FORBIDDEN`，重复删除幂等；阅读类接口对已删除诊断返回 `BUSINESS_NOT_FOUND`。
- 诊断历史列表与详情页新增删除入口，二次确认后清空当前选中并刷新历史与案例库。
- 影响：`DiagnosisService`、`ApiController`、`Store`、共享契约与 OpenAPI、AIOps 前端与测试。
- 验证入口：`mvn -q test`、`npm run contracts:test`、`npm run frontend:test`、`npm run docs:build`。

## 2026-12-11

### 待改动清单建档

- 新增 `docs/backlog.md`，记录已确认的诊断/案例删除或归档、报告落库去重、前端传输层统一、异常日志、测试拆分与单库参数收敛事项。
- 仅文档，无代码行为变化；结构性改动后续按 AGENTS 约定走 OpenSpec。
- 验证入口：`npm run docs:build`。

### SSE 心跳与诊断轮询优化 `ca1b29f`

- 聊天与诊断 SSE 建连后立即发送 `connected` 注释帧，空闲每 15 秒发送 `ping` 注释帧，避免规划或模型长调用期间中间层空闲断流，并让服务端尽快发现断连。
- 诊断事件回放轮询从 200ms 放宽到 500ms，降低每个连接的 SQLite 查询频率；`Last-Event-ID` 与终态退出逻辑不变。
- 影响：仅 SSE 传输层，无接口契约变化；前端解析器忽略注释帧，无需改动。
- 验证入口：`mvn -q test`、`npm run frontend:test`。

### 按用户手动清理任务事件 `ca1b29f`

- 新增 `POST /maintenance/events:cleanup`，默认 dry-run，`confirm=true` 才删除；仅清理当前 Bearer 用户已结束且 `completed_at` 早于截止时间的事件回放副本。
- 只删除 `background_job_events`，不删除 `background_jobs`、诊断历史、报告或证据链；`olderThanDays` 取值 1–3650。
- 影响：OpenAPI 与 `packages/api-contracts` 新增类型；运维说明见[运维与监控](/operations-and-monitoring)。
- 验证入口：`mvn -q test`（owner 隔离、dry-run、保留近期/运行中/他人事件）、`npm run contracts:test`。

### 文档治理：README 精简与项目契约 `9a01390`

- README 从 440 行精简为概览、文档导航、功能表、快速开始、检查构建与目录结构；配置、运维、清理、联调与常见问题下沉到现有 docs。
- 新建 `AGENTS.md` 作为项目优先读取的契约文件，写入技术栈、硬约束、开发规范、验证命令与文档职责。
- 删除无引用的示例 Skill 文档与重复的 `infra/README.md`；诊断输入规则迁入联调教程，事件清理与常见问题迁入运维文档。

### 诊断历史分页与检索 N+1 消除 `8b985fb`

- 诊断历史按更新时间倒序分页返回摘要，每页 50 条，前端支持“加载更多”；列表不再携带完整报告与后台任务，详情与证据按需拉取。
- 知识检索改为批量取文档，消除列表与检索的 N+1 查询；已删除或不可用文档被跳过，并在聊天中提示跳过来源数量。
- 影响：`GET /aiops/diagnoses` 响应结构、诊断与聊天服务、`aiops` 前端 store；OpenAPI 与共享契约同步。
- 验证入口：`mvn -q test`、`npm run contracts:test`、`npm run frontend:test`。

### MCP / 就绪检查缓存、会话过期与停机收尾 `6ec50c7`

- MCP 工具目录按连接缓存 60 秒，`mcp.catalogCacheSeconds` 可调，`0` 关闭；保存、检查或删除连接会立即使缓存失效。
- `/ready` 复用最近一次依赖检查结果（`backend.readyCacheSeconds`，默认 30 秒），`/config/check` 保持实时。
- 登录会话增加有效期（`auth.sessionTtlDays`，默认 30 天）、过期清理与 `last_seen` 节流；迁移 `V4.sql` 新增 `auth_sessions.expires_at` 及索引。
- 后台任务停机时等待执行线程退出，避免半完成状态。
- 验证入口：`mvn -q test`（缓存、过期与停机用例）。

### 文档修正 `ec314db`

- CLS 配置示例地域统一改为北京（`ap-beijing`）。

## 2026-12-10

### 视觉重构“墨与青瓷”并更名智维 `fadf443`

- 重建全局设计令牌、侧栏、登录页与四个主页面；移除英文眉标、装饰胶囊和卡片套卡片。
- 修复空对话自动滚底导致的标题裁切；浏览器标题跟随 `frontend.title`。
- 影响：37 个前端文件及配置模板，仅界面层，无接口变化。
- 验证入口：`npm run frontend:typecheck`、`npm run frontend:test`、`npm run frontend:build`。

### 删除遗留前端传输层与手动保存案例 `050e802`

- 移除仅被测试引用的 `protectedDataClient`、`protectedDataState`、`authState` 旧层、占位视图与 `saveLegacy` 接口、契约和测试桩，净删约 1790 行。
- 成功诊断仍自动沉淀案例，不影响主流程。
- 验证入口：`mvn -q test`、`npm run contracts:test`、`npm run frontend:test`。

### 工具返回转为可读证据链 `e4ab6c8`

- 后端新增证据摘要器，前端新增证据摘要模块并重构证据链组件；工具原始返回转换为“命中 N 条日志”“聚合结果为 0”“索引已开启”等结论。
- 证据按报告引用顺序展示支持、无数据、失败三类结论，保留完整证据 ID；原始数据仍保存在证据 payload。
- 验证入口：`mvn -q test`（证据摘要用例）、`npm run frontend:test`。

### 诊断报告阅读布局 `8b46975`

- 1440px 及以下采用“历史 + 报告”两栏，报告自然展开整页滚动；更宽屏保持三栏。
- 新增“展开阅读 / 退出阅读”通栏模式；报告隐藏重复的模型一级标题并移除标题 emoji。
- 验证入口：`npm run frontend:test`（布局与 Markdown 用例）。

### 文档详情滚动与 MCP 工具列表 `48359bb`

- 文档详情移除外层与分片预览的 `max-height` / `overflow-y`，仅文档列表作为唯一滚动容器。
- MCP 页面移除工具搜索框及匹配逻辑，工具完整展示，仅保留连接搜索。
- 验证入口：`npm run frontend:test`（滚动约束与工作台呈现用例）。

### 诊断与长会话数据态 `604990d`

- 会话侧栏历史列表增高；历史诊断时间线提示查看持久化执行证据；移动端选择历史后自动滚动到报告。
- 验证入口：`npm run frontend:test`。

### 本地基础设施与忽略规则 `6171287` `66f432c`

- MinIO 改用公共替代镜像 `alpine/minio`，规避官方镜像下架后无法拉取。
- 忽略 `.vscode` 与 `.trae-html-share-packages` 等本地编辑器、临时分享目录。

## 2026-12-07

### 文档整理与参考补充 `4dd8fee` `bd27f0d` `d47bfac`

- 删除 `AGENTS.md`、仓库内 OpenSpec 发布技能副本与 `scripts/implementation-plan.json` 等冗余说明。
- 新增同类项目与设计参考，补充相似度抽查记录，并在 README 与文档首页挂链。

## 2026-11-23

### OpenSpec 升级与技能全局化 `b86fbc5`

- 升级 OpenSpec 至 2.1.1，技能统一安装到 `~/.agents/skills`，删除仓库内 `.codex/skills` 副本。
- 同步依赖声明与锁文件，避免每个项目重复维护。

## 2026-11-02

### 初始基线 `373e54c`

- 初始化 OncallAgent AIOps 工作台：Spring Boot + AgentScope 后端、Vue 3 工作台、SQLite 持久化、Milvus 检索、MCP 与智能诊断，附带 27 项 OpenSpec 规格与设计记录。

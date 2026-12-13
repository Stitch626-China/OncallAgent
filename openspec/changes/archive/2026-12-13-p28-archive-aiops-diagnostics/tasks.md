# Tasks

## 1. 契约与类型

- [x] 1.1 在 `packages/api-contracts/src/protected-data.ts` 为诊断摘要与案例增加 `archivedAt: string | null`，为诊断列表参数增加 `includeArchived`，新增归档/取消归档响应类型；运行 `npm run contracts:typecheck` 通过。
- [x] 1.2 在 `packages/api-contracts/src/openapi.ts` 增加 `:archive` / `:unarchive` 路径、`includeArchived` 参数和归档响应 schema；运行 `npm run openapi:export` 并确认 `src/main/resources/openapi.json` 包含新路径；运行 `npm run contracts:test` 通过。

## 2. 后端归档核心

- [x] 2.1 将 `Store` 的 `TransactionTemplate` 提升为字段并提供受控事务方法；为 `Store.page(...)` 增加内部附加过滤条件参数，确认现有诊断分页测试通过。
- [x] 2.2 在 `DiagnosisService` 实现终态校验、归档/取消归档、诊断与案例同步写入；`list()` 按 `includeArchived` 在 SQL 层过滤，`cases()` 按同一语义过滤；运行 `mvn -q test` 通过。
- [x] 2.3 在 `persistCase()` 保存案例前重读诊断 `archivedAt` 并继承，配合 `archive()` 的同步串行化；新增“归档后案例任务才完成”的后端测试并通过。
- [x] 2.4 在 `ApiController` 增加 `POST /aiops/diagnostics/{id}:archive` 与 `:unarchive` 路由，owner 只从 Bearer token 解析；新增 HTTP 测试覆盖成功、运行中 409、跨用户 403 与重复操作幂等，并运行 `mvn -q test` 通过。

## 3. 前端交互

- [x] 3.1 在 `aiopsClient.ts` 增加 `archiveDiagnostic`、`unarchiveDiagnostic`、诊断列表 `includeArchived` 与案例列表 `includeArchived` 参数；补充 client 或 store 测试并通过 `npm run frontend:test`。
- [x] 3.2 在 `stores/aiops.ts` 增加 `showArchived` 状态、归档/取消归档动作与列表刷新逻辑；新增 store 测试覆盖默认过滤、显示归档和失败回滚，并通过 `npm run frontend:test`。
- [x] 3.3 在 `AiopsView.vue` 与 `AiopsCaseLibrary.vue` 增加归档/取消归档入口、已归档标识和“显示已归档”筛选；新增组件测试并通过 `npm run frontend:typecheck && npm run frontend:test`。

## 4. 文档与集成验证

- [x] 4.1 更新 `docs/coverage.md` 中 P21/P22/P23/P28 的实现位置与验证入口，运行 `npm run docs:build` 通过。
- [x] 4.2 在 `docs/changelog.md` 追加本次归档能力记录，运行 `npm run docs:build` 通过。
- [x] 4.3 执行完整验证：`mvn -q clean test`、`npm run contracts:typecheck && npm run contracts:test`、`npm run frontend:typecheck && npm run frontend:test && npm run frontend:build`、`npm run docs:build`、`git diff --check`，全部通过。

## Workflow follow-up

- 评审通过后执行 `openspec validate p28-archive-aiops-diagnostics` 并确认无错误。
- 实现完成后执行 `openspec archive p28-archive-aiops-diagnostics`，同步主规格并归档变更。
- 运行 `node scripts/sync-wiki.mjs` 生成 `docs/changes` 与 wiki 侧栏，不手改生成文件。

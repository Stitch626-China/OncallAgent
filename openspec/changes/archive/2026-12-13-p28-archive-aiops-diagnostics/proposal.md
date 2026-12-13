# Proposal

## Why

失败诊断和错误案例目前只能永久留在历史里，用户没有可逆的隐藏手段；直接删除又违背“诊断证据链永久保留”的硬约束。归档可以在不删除任何证据、任务和事件的前提下，给用户一个整理历史、降低列表噪音的出口。

## What Changes

- 诊断资源增加 `archivedAt` 标记；归档一个诊断时，同步归档其自动生成的结构化案例，取消归档时同步恢复。
- 仅允许当前用户对终态诊断（`succeeded` / `failed` / `cancelled`）执行归档；`queued` / `running` 返回 `BUSINESS_CONFLICT`。
- 诊断历史与案例库默认排除已归档项；诊断列表新增 `includeArchived` 查询参数用于查看归档内容。
- 新增 `POST /aiops/diagnostics/{id}:archive` 与 `POST /aiops/diagnostics/{id}:unarchive`，同步共享契约与 OpenAPI。
- 归档只影响列表展示，不修改 `steps / audit / evidence / report / report_evidence / checkpoint / case` 数据，不删除 `background_jobs` 与事件，也不停用案例派生的知识文档、索引和向量；案例知识继续参与聊天检索。
- 不新增 SQL 迁移：`archivedAt` 保存在 `resources.data` JSON 中，列表使用 `json_extract(data,'$.archivedAt') IS NULL` 在 SQL 层过滤，保证分页正确。
- 补充归档状态、列表过滤、跨用户隔离、案例联动和案例任务延迟完成的自动测试。

## Capabilities

### New Capabilities

- `p28-archive-aiops-diagnostics`: 诊断与自动案例的可逆归档、取消归档、默认列表隐藏与归档状态读取。

### Modified Capabilities

- `p21-run-aiops-diagnosis-and-store-evidence`: 诊断历史列表默认排除归档项，并支持 `includeArchived` 查看。
- `p22-persist-and-automate-diagnosis-cases`: 案例归档状态跟随诊断；案例任务在诊断归档后完成时继承 `archivedAt`。
- `p23-build-final-aiops-workspace`: AIOps 工作台提供归档/取消归档入口、归档状态展示与“显示已归档”筛选。

## Impact

- 后端：`aiops/DiagnosisService.java`、`api/ApiController.java`、`store/Store.java`（列表过滤）。
- 契约：`packages/api-contracts/src/protected-data.ts`、`packages/api-contracts/src/openapi.ts`，重新生成 `src/main/resources/openapi.json`。
- 前端：`apps/frontend/src/aiops/aiopsClient.ts`、`stores/aiops.ts`、`views/AiopsView.vue`、`components/AiopsCaseLibrary.vue` 与相关测试。
- 文档：`docs/coverage.md`、`docs/changelog.md`。
- 数据与外部依赖：无新增迁移；不删除证据、任务、事件、知识文档或向量，不改变 Milvus 与检索行为。

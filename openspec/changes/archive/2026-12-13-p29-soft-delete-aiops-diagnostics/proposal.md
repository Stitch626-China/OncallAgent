## Why

归档只能把诊断从默认列表移到“已归档”，用户仍缺少“彻底从工作台移除”的出口；但硬删除证据链违背“诊断证据链永久保留”的硬约束。需要明确一种软删除语义：只移除可见性，不删除任何证据与派生数据。

## What Changes

- 新增 `DELETE /aiops/diagnostics/{diagnosticId}`：仅限当前用户本人、终态（`succeeded` / `failed` / `cancelled`）诊断。
- 删除写入 `deletedAt`，不修改 `archivedAt`；诊断与自动生成案例立即从历史列表、归档视图、案例库、详情与证据链接口中消失。
- 删除不可恢复，不提供 restore 接口；重复删除幂等返回当前 `deletedAt`。
- 不删除 `steps / audit / evidence / report / report_evidence / checkpoint / case`、后台任务与事件，也不停用案例派生的知识文档、索引与向量；`AGENTS.md` 的永久保留硬约束保持不变。
- 运行中诊断删除返回 `BUSINESS_CONFLICT`；跨用户删除返回 `AUTH_FORBIDDEN`。
- 诊断历史列表与诊断详情页提供删除入口，二次确认后调用接口；成功后清空当前选中并刷新历史与案例库。
- 共享契约与 OpenAPI 新增 `AiopsDiagnosticDeleteResponse`（`taskId`、`deletedAt`），前端客户端与 store 增加删除方法。
- 已删除诊断的案例任务若延迟完成，新案例继承 `deletedAt`，不得重新出现在案例库。

## Capabilities

### New Capabilities

- `p29-soft-delete-aiops-diagnostics`: 诊断软删除的核心语义、owner 隔离、幂等、终态限制与案例联动可见性。

### Modified Capabilities

- `p21-run-aiops-diagnosis-and-store-evidence`: 诊断历史、详情、证据链与 SSE 查询需要隐藏已删除诊断。
- `p22-persist-and-automate-diagnosis-cases`: 案例列表需要隐藏已删除诊断的案例，延迟完成案例继承删除状态。
- `p23-build-final-aiops-workspace`: 诊断历史列表与详情页新增删除入口和确认交互。

## Impact

- 后端：`ApiController` 诊断路由、`DiagnosisService` 删除与查询过滤、`Store` 分页过滤条件组合。
- 契约：`packages/api-contracts/src/protected-data.ts`、`openapi.ts` 与 `src/main/resources/openapi.json`。
- 前端：`aiopsClient.ts`、`stores/aiops.ts`、`AiopsHistory.vue`、`AiopsView.vue` 及测试。
- 数据：`deletedAt` 存于资源 JSON，不新增 SQL 迁移；不改变现有归档字段。
- 文档：更新 `docs/coverage.md`、`docs/changelog.md` 与 `docs/backlog.md`（删除语义从待定转为已定）。

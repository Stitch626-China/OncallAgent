## Context

诊断资源以 SQLite `resources(kind='diagnostic')` 为事实源，`steps / audit / evidence / report / checkpoint / case` 通过 `parent` 关联；证据链按 `AGENTS.md` 永久保留。p28 已提供可逆归档 `archivedAt`，列表通过 `json_extract(data,'$.archivedAt') IS NULL` 在 SQL 层过滤。当前没有任何删除入口，`Store.delete()` 只做物理删除，无法表达“移除入口但保留证据”。

## Goals / Non-Goals

**Goals:**

- 提供不可恢复的“删除”出口，删除后诊断与自动案例从所有用户可见入口消失。
- 不删除任何证据链、后台任务、事件、案例派生知识文档、索引或向量，保持硬约束不变。
- owner 隔离、终态限制、幂等与归档/删除优先级明确。
- 前端在历史列表与详情页提供一致的删除交互。

**Non-Goals:**

- 不提供恢复接口或回收站；删除后只能通过数据库侧人工处理。
- 不实现管理员视角或审计后台。
- 不删除、不重建 Milvus 向量，也不改动 SQL 迁移。

## Decisions

### 1. 用资源 JSON 的 `deletedAt` 表达软删除

诊断与案例新增 `deletedAt` 字段，写入方式与 `archivedAt` 一致，不新增表或迁移。

- 备选：物理删除。被否决，级联范围覆盖资源子表、任务事件与向量，且直接违反永久保留硬约束。
- 备选：在 `archivedAt` 上增加布尔标记。被否决，归档可逆、删除不可逆，混合语义会让列表与恢复逻辑变复杂。

### 2. 过滤在 SQL 分页内完成，且删除优先于归档

`DiagnosisService.list` 始终追加 `json_extract(data,'$.deletedAt') IS NULL`；未传 `includeArchived` 时再追加归档过滤，两者用 `AND` 组合，保证分页与 `nextOffset` 正确。案例列表在服务层同时排除 `deletedAt` 与（未显示归档时的）`archivedAt`。

### 3. 访问控制与错误语义

- `delete(owner, task)` 先 `store.get`，由 Store 完成 owner 校验；跨用户保持 `AUTH_FORBIDDEN`。
- 非终态（`accepted` / `running`）返回 `BUSINESS_CONFLICT`。
- 已删除再次删除返回当前 `deletedAt`，状态码 200，保证幂等。
- `get` / `chain` / SSE 在读取到 `deletedAt` 非空时返回 `BUSINESS_NOT_FOUND`；`archive` / `unarchive` 对已删除诊断同样返回 `BUSINESS_NOT_FOUND`。

### 4. 删除事务与并发

删除在单个事务内写入诊断与全部子案例的 `deletedAt`。`delete`、`archive` 与案例生成 `persistCase` 在服务实例上串行化，避免“删除瞬间案例任务完成”把未标记案例写回可见列表；案例生成仍从最新诊断继承 `archivedAt` 与 `deletedAt`。

### 5. 接口与契约

新增 `DELETE /aiops/diagnostics/{diagnosticId}`，返回 `AiopsDiagnosticDeleteResponse { taskId, deletedAt }`；OpenAPI operationId 为 `deleteAiopsDiagnostic`。不新增恢复接口。

### 6. 前端入口与状态收尾

历史列表新增删除按钮（阻止冒泡，避免误触选中），详情页头部新增“删除诊断”按钮；执行前使用原生确认框，文案说明“仅移除入口，证据链永久保留”。删除成功后从本地历史移除、清空当前报告与证据链、刷新案例库；冲突时展示错误且不移除列表项。

## Risks / Trade-offs

- [数据仍可通过数据库访问] → 在规格与运维文档中明确“删除仅改变可见性”，未来管理端必须显式忽略过滤。
- [删除与案例任务并发] → 服务级串行化并在案例生成时继承 `deletedAt`；补充延迟完成用例。
- [已打开的 SSE 在删除后断开] → 详情读取统一走 `get`，删除后返回 `BUSINESS_NOT_FOUND`，前端清空选中并停止轮询。
- [幂等与 404 边界混淆] → 删除接口对已删除资源返回 200；读取类接口返回 404，规格中分别描述。

## Migration Plan

- 无数据库迁移；`deletedAt` 仅在删除时写入，旧数据按未删除处理。
- 部署顺序：后端与契约先上线，再上线前端；旧前端不调用新接口，行为不变。
- 回滚：移除 DELETE 路由与过滤条件即可恢复全部数据可见，底层证据未被修改。

## Open Questions

- 是否需要面向运维的恢复工具或审计事件；当前按非目标处理，后续如需要单独立项。

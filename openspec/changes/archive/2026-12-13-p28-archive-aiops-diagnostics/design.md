# Design

## Context

参见 `proposal.md` 的 Why。当前诊断与结构化案例都是 `resources` 表中的 JSON 行：诊断列表由 `DiagnosisService.list()` 调用 `Store.page(kind, owner, parent, timeField, limit, offset)` 分页，案例列表由 `cases()` 调用 `store.list("case", owner, null)`；两者都没有归档字段。诊断成功后由 `diagnosis_case` 任务调用 `persistCase()` 生成案例、知识文档与索引。证据链按硬约束永久保留，因此本设计不删除任何行。

## Goals / Non-Goals

**Goals:**

- 归档与取消归档可逆，诊断和自动案例状态一致。
- 诊断历史与案例库默认隐藏归档项，分页偏移正确。
- 归档后详情、证据链、报告仍可读取，检索、任务与事件不受影响。

**Non-Goals:**

- 不提供 DELETE，不清理证据、任务、事件、知识文档或向量。
- 不做管理员归档或跨用户操作，仍严格 owner-scoped。
- 不新增 SQL 迁移或表达式索引，除非后续单用户历史规模证明必要。
- 不改变历史排序：归档不修改 `updatedAt`。

## Decisions

1. **`archivedAt` 存入 `resources.data` JSON，不新增迁移。**
   - 旧诊断没有该字段时 `json_extract` 返回 NULL，视为未归档，兼容现有数据；回滚时旧代码忽略该字段即可。

2. **仅终态诊断可归档。**
   - `queued` / `running` 返回 `BUSINESS_CONFLICT`，避免对运行中任务产生歧义；`succeeded` / `failed` / `cancelled` 允许归档。

3. **诊断与案例在同一事务内同步归档。**
   - 将 `Store` 构造函数中已有的 `TransactionTemplate` 提升为字段，新增受控的 `inTransaction(...)`；归档时同时写 `diagnostic` 和已存在的 `case`。
   - 若案例尚未生成，归档只写诊断；`persistCase()` 在最终保存案例前重新读取诊断的 `archivedAt` 并继承。
   - `archive()` 与 `persistCase()` 都使用实例级 `synchronized`，在单实例 SQLite 部署下串行化“归档”和“案例任务完成”的竞态。

4. **列表过滤在 SQL 层完成。**
   - `Store.page(...)` 增加一个仅供内部常量使用的附加 WHERE 参数；诊断默认追加 `AND json_extract(data,'$.archivedAt') IS NULL`，`includeArchived=true` 时不追加。
   - 先过滤再分页，避免归档项占用页码或导致 `nextOffset` 错位。
   - 案例列表没有分页，直接在 Java 侧按 `archivedAt` 过滤，保持实现简单。

5. **归档不修改 `updatedAt`。**
   - 归档是展示状态而非内容变更；保持 `updatedAt` 可让取消归档后历史回到原位置。
   - 重复归档保留首次 `archivedAt`；重复取消归档保持 NULL，保证幂等。

6. **接口沿用既有动作风格。**
   - 新增 `POST /aiops/diagnostics/{id}:archive` 与 `POST /aiops/diagnostics/{id}:unarchive`，与 `:stream` / `:cancel` 一致，不引入 DELETE 语义。
   - 响应返回 `{taskId, archivedAt}`；诊断列表新增可选 `includeArchived` 查询参数。
   - 备选方案是 `DELETE` 或 `PATCH status`；前者与证据保留冲突，后者与现有动作路由风格不一致，均放弃。

7. **契约与前端显式暴露归档状态。**
   - `AiopsDiagnosticSummary` 与 `AiopsDiagnosticCase` 增加 `archivedAt: string | null`；新增归档响应类型和 `includeArchived` 参数。
   - 前端 client/store 增加归档、取消归档与 `showArchived` 状态；历史与案例库共用“显示已归档”语义。
   - 归档成功后只刷新列表与当前摘要，不关闭详情；失败时不改本地状态，避免误显示。

8. **归档不影响案例知识检索。**
   - 不修改案例派生文档的 `indexStatus`、chunks 或 Milvus 向量；归档只影响历史与案例列表展示。
   - 这是与“删除案例知识”方案的关键取舍，按已确认的产品决策保留检索能力。

## Risks / Trade-offs

- **案例任务与归档并发** → `archive()` / `persistCase()` 串行化，且案例保存前重读诊断 `archivedAt`；自动测试覆盖“归档后案例任务才完成”。
- **`json_extract` 按行计算** → 仅作用于当前 owner 的诊断历史分页；单用户历史规模可控，若未来显著增长再追加 V5 表达式索引。
- **归档项仍可通过详情直达** → 这是预期行为，用“已归档”标识和“显示已归档”筛选表达，不伪装成删除。
- **契约新增必填 `archivedAt`** → 同步更新前端 fixture、契约测试与 OpenAPI 生成文件，避免测试桩编译失败。
- **历史与案例两个列表过滤不一致** → 统一使用同一字段和 `includeArchived` 语义，测试同时覆盖两个列表。
- **归档不改变更新时间** → 若产品希望归档后置顶或置底，需要另行决定；当前设计选择保持原排序。

## Migration Plan

- 无数据库迁移；部署后旧诊断没有 `archivedAt`，自动视为未归档。
- 回滚安全：旧代码忽略 `archivedAt`，仍可读取全部数据，无需数据修复。
- 发布顺序：后端与契约 → 重新导出 `openapi.json` → 前端；新增字段与查询参数向后兼容。

## Open Questions

无。产品语义已在提案前确认：诊断与案例一起归档、支持取消归档、案例知识继续参与检索。

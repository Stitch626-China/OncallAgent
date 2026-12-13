# p28-archive-aiops-diagnostics Specification

## Purpose
提供诊断与自动案例的可逆归档能力，让用户在不删除证据、任务和知识的前提下整理历史、降低列表噪音。

## Requirements

### Requirement: P28 诊断与案例可逆归档

系统 SHALL 允许当前用户对终态诊断执行归档和取消归档，并同步其自动生成案例的 `archivedAt` 状态；归档不得删除诊断、证据链、后台任务、事件、案例派生知识文档或向量。

#### Scenario: 归档终态诊断

- **WHEN** 用户对本人 `succeeded` / `failed` / `cancelled` 诊断调用归档
- **THEN** 诊断与其案例的 `archivedAt` 被写入并返回，证据链、任务与事件保持不变

#### Scenario: 取消归档

- **WHEN** 用户对本人已归档诊断调用取消归档
- **THEN** 诊断与案例的 `archivedAt` 被清空，默认列表重新显示该诊断

#### Scenario: 运行中拒绝归档

- **WHEN** 诊断处于 `queued` / `running`
- **THEN** 系统返回 `BUSINESS_CONFLICT`，且不写入 `archivedAt`

### Requirement: P28 归档隔离与幂等

系统 SHALL 仅允许资源 owner 归档或取消归档；重复归档或取消归档 SHALL 返回当前状态，不产生重复数据或错误状态。

#### Scenario: 跨用户归档

- **WHEN** 用户尝试归档或取消归档他人的诊断
- **THEN** 系统返回 `AUTH_FORBIDDEN`，他人资源状态不变

#### Scenario: 重复归档

- **WHEN** 已归档诊断再次归档，或未归档诊断再次取消归档
- **THEN** 系统返回成功且 `archivedAt` 保持不变，不写入重复数据

### Requirement: P28 案例任务延迟完成

系统 SHALL 在诊断已归档后完成的案例任务中继承诊断的 `archivedAt`，避免归档案例重新出现在默认列表。

#### Scenario: 归档后案例任务完成

- **WHEN** 诊断归档时案例任务尚未完成，随后案例任务生成结构化案例
- **THEN** 新案例继承诊断的 `archivedAt`，默认案例列表不显示该案例

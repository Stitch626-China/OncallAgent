# p29-soft-delete-aiops-diagnostics Specification

## Purpose
TBD - created by archiving change p29-soft-delete-aiops-diagnostics. Update Purpose after archive.
## Requirements
### Requirement: P29 诊断软删除

系统 SHALL 仅允许当前用户对本人终态诊断执行 `DELETE`；删除写入 `deletedAt`，并立即使诊断从历史、详情与证据链接口不可见；系统 SHALL NOT 删除 `steps / audit / evidence / report / report_evidence / checkpoint / case`、后台任务、事件或案例派生数据。

#### Scenario: 删除终态诊断

- **WHEN** 用户对本人 `succeeded` / `failed` / `cancelled` 诊断调用删除
- **THEN** 系统返回 `deletedAt`，诊断与案例从默认列表、归档视图与案例库消失，证据链、任务与事件保持不变

#### Scenario: 运行中拒绝删除

- **WHEN** 诊断处于 `accepted` / `running` 等非终态
- **THEN** 系统返回 `BUSINESS_CONFLICT`，且不写入 `deletedAt`

#### Scenario: 删除后读取详情

- **WHEN** 用户读取已删除诊断的详情、证据链或订阅其事件流
- **THEN** 系统返回 `BUSINESS_NOT_FOUND`，不返回报告、步骤或证据内容

### Requirement: P29 删除隔离与幂等

系统 SHALL 仅允许资源 owner 删除本人诊断；重复删除 SHALL 返回当前 `deletedAt`，不重复写入或报错。

#### Scenario: 跨用户删除

- **WHEN** 用户尝试删除他人的诊断
- **THEN** 系统返回 `AUTH_FORBIDDEN`，他人资源状态不变

#### Scenario: 重复删除

- **WHEN** 已删除诊断再次删除
- **THEN** 系统返回相同 `deletedAt`，不产生重复数据或错误状态

### Requirement: P29 删除优先于归档

系统 SHALL 让 `deletedAt` 过滤优先于 `archivedAt`：已删除诊断在任何列表、归档视图或案例库中均不得返回；对已删除诊断归档或取消归档 SHALL 返回 `BUSINESS_NOT_FOUND`。

#### Scenario: 归档视图不返回已删除

- **WHEN** 用户以 `includeArchived=true` 查询诊断历史或案例
- **THEN** 结果不包含 `deletedAt` 非空的诊断与案例

#### Scenario: 已删除诊断归档

- **WHEN** 用户对已删除诊断调用归档或取消归档
- **THEN** 系统返回 `BUSINESS_NOT_FOUND`，归档状态不变

### Requirement: P29 删除后案例任务延迟完成

系统 SHALL 在诊断已删除后完成的案例任务中继承 `deletedAt`，避免已删除诊断的案例重新出现在案例库。

#### Scenario: 删除后案例任务完成

- **WHEN** 诊断删除时案例任务尚未完成，随后生成结构化案例
- **THEN** 新案例继承诊断的 `deletedAt`，案例库不显示该案例

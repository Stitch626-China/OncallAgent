# Spec Delta

## ADDED Requirements

### Requirement: P21 诊断历史删除过滤

系统 SHALL 在所有诊断历史查询中排除 `deletedAt` 非空诊断，且该过滤优先于 `includeArchived`；读取已删除诊断的详情、证据链或 SSE 时 SHALL 返回 `BUSINESS_NOT_FOUND`。

#### Scenario: 默认列表隐藏已删除

- **WHEN** 用户查询诊断历史且未传 `includeArchived`
- **THEN** 结果不包含 `deletedAt` 非空诊断，分页与 `nextOffset` 不受影响

#### Scenario: 归档视图仍隐藏已删除

- **WHEN** 用户以 `includeArchived=true` 查询诊断历史
- **THEN** 结果包含未删除的归档项，但不包含已删除诊断

#### Scenario: 删除后读取详情与证据链

- **WHEN** 用户读取已删除诊断的详情、证据链或订阅事件流
- **THEN** 系统返回 `BUSINESS_NOT_FOUND`，不返回报告、步骤或证据内容

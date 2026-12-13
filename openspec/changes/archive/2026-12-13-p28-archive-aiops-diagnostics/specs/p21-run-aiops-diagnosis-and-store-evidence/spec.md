# Spec Delta

## ADDED Requirements

### Requirement: P21 诊断历史归档过滤

系统 SHALL 在诊断历史列表默认排除已归档诊断，并支持 `includeArchived=true` 返回归档项；过滤必须在分页查询内完成，归档项不得占用默认列表的页码或偏移。

#### Scenario: 默认列表排除归档

- **WHEN** 用户查询诊断历史且未传 `includeArchived`
- **THEN** 只返回未归档诊断，`nextOffset` 与分页结果不受归档项影响

#### Scenario: 查看已归档诊断

- **WHEN** 用户以 `includeArchived=true` 查询诊断历史
- **THEN** 返回未归档与已归档诊断，且每项包含 `archivedAt`

#### Scenario: 打开归档诊断详情

- **WHEN** 用户读取已归档诊断的详情或证据链
- **THEN** 系统仍返回完整诊断、报告和证据链，不因归档而隐藏数据

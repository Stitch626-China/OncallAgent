# Spec Delta

## ADDED Requirements

### Requirement: P23 归档交互

系统 SHALL 在 AIOps 工作台提供归档与取消归档入口、归档状态标识和“显示已归档”筛选；归档成功后 SHALL 刷新诊断历史与案例列表，并明确提示归档不会删除证据。

#### Scenario: 归档诊断

- **WHEN** 用户在诊断历史或详情中归档终态诊断
- **THEN** 界面展示已归档状态，默认历史与案例列表移除对应项

#### Scenario: 查看已归档内容

- **WHEN** 用户开启“显示已归档”筛选
- **THEN** 历史与案例列表展示归档项及其 `archivedAt`

#### Scenario: 归档冲突提示

- **WHEN** 用户对运行中诊断归档，或接口返回冲突
- **THEN** 界面展示明确错误，且不把本地状态改为已归档

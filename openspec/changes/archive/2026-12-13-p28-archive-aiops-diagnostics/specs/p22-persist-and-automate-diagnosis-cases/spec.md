# Spec Delta

## ADDED Requirements

### Requirement: P22 案例归档联动

系统 SHALL 让结构化案例的归档状态跟随其诊断：归档诊断时同步写入案例 `archivedAt`，取消归档时同步清空；SHALL NOT 删除或停用案例派生的知识文档、索引与向量。

#### Scenario: 归档诊断联动案例

- **WHEN** 诊断归档且其结构化案例已存在
- **THEN** 案例 `archivedAt` 同步写入，默认案例列表不再显示该案例

#### Scenario: 取消归档联动案例

- **WHEN** 已归档诊断取消归档
- **THEN** 对应案例 `archivedAt` 清空，案例列表恢复显示

#### Scenario: 归档后继续检索案例知识

- **WHEN** 案例因诊断归档而隐藏
- **THEN** 案例派生的知识文档、索引和向量保持可用，聊天检索与引用行为不变

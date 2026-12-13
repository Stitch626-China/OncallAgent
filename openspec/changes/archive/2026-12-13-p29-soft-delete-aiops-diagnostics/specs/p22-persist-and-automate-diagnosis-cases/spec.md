# Spec Delta

## ADDED Requirements

### Requirement: P22 案例删除联动

系统 SHALL 在诊断删除时同步写入其结构化案例的 `deletedAt`；案例列表 SHALL 排除 `deletedAt` 非空案例；SHALL NOT 删除或停用案例派生的知识文档、索引与向量。

#### Scenario: 删除诊断联动案例

- **WHEN** 诊断软删除且其结构化案例已存在
- **THEN** 案例 `deletedAt` 同步写入，案例库不再显示该案例

#### Scenario: 删除后继续检索案例知识

- **WHEN** 案例因诊断删除而隐藏
- **THEN** 案例派生的知识文档、索引和向量保持可用，聊天检索与引用行为不变

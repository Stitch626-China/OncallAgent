# Spec Delta

## ADDED Requirements

### Requirement: P11 词法索引同步

系统 SHALL 在分片落库、删除与重建索引时同步维护 FTS5 词法索引；索引同步 SHALL 由数据库触发器完成，SHALL NOT 复制分片正文到索引表。

#### Scenario: 重建索引替换旧分片

- **WHEN** 文档重新执行索引任务并删除旧分片后写入新分片
- **THEN** 词法索引只保留新分片条目，旧分片不再被检索命中

#### Scenario: 删除文档

- **WHEN** 用户删除文档或删除知识库内容
- **THEN** 对应分片与词法条目同时移除，Milvus 向量与正文表保持原有删除语义

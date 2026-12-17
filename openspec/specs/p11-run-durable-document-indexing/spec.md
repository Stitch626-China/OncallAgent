# p11-run-durable-document-indexing Specification

## Purpose
在Java与AgentScope工作台中提供持久文档索引流水线，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P11 持久索引

系统 SHALL 上传仅保存文档；显式创建index task并入队；切分、分批Embedding、删除旧向量、一次批量Milvus插入及SQLite落库保序，失败可重试而不能标记成功。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用持久索引
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

### Requirement: P11 验证与失败边界

系统 SHALL 在持久索引的输入校验、用户归属和外部失败边界返回明确结果，不伪造成功、日志、向量或来源；自动测试使用临时配置和外部边界桩，真实服务验收单独记录。

#### Scenario: 校验或依赖失败

- **WHEN** 输入无效、访问其他用户资源或对应必需依赖不可用
- **THEN** 系统通过统一错误或明确检查结果报告问题，保持用户隔离及正确持久状态

### Requirement: P11 可追溯交付

系统 SHALL 在docs/coverage.md提供本功能实现位置与可重复执行的验证入口。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅本功能的实现与验证入口
- **THEN** 文档包含可定位的实现路径和验证命令，页面的正文引用有效

### Requirement: P11 词法索引同步

系统 SHALL 在分片落库、删除与重建索引时同步维护 FTS5 词法索引；索引同步 SHALL 由数据库触发器完成，SHALL NOT 复制分片正文到索引表。

#### Scenario: 重建索引替换旧分片

- **WHEN** 文档重新执行索引任务并删除旧分片后写入新分片
- **THEN** 词法索引只保留新分片条目，旧分片不再被检索命中

#### Scenario: 删除文档

- **WHEN** 用户删除文档或删除知识库内容
- **THEN** 对应分片与词法条目同时移除，Milvus 向量与正文表保持原有删除语义

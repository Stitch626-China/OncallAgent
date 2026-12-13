# p22-persist-and-automate-diagnosis-cases Specification

## Purpose
在Java与AgentScope工作台中提供诊断案例自动沉淀与知识闭环，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P22 案例知识闭环

系统 SHALL 成功且有报告才由独立持久case任务幂等保存结构化案例和diagnostic-case Markdown并正常索引；保留诊断/report/evidence metadata；legacy手动路径只创建文档及任务，重复冲突，不创建结构化case。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用案例知识闭环
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

### Requirement: P22 验证与失败边界

系统 SHALL 在案例知识闭环的输入校验、用户归属和外部失败边界返回明确结果，不伪造成功、日志、向量或来源；自动测试使用临时配置和外部边界桩，真实服务验收单独记录。

#### Scenario: 校验或依赖失败

- **WHEN** 输入无效、访问其他用户资源或对应必需依赖不可用
- **THEN** 系统通过统一错误或明确检查结果报告问题，保持用户隔离及正确持久状态

### Requirement: P22 可追溯交付

系统 SHALL 在docs/coverage.md提供本功能实现位置与可重复执行的验证入口。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅本功能的实现与验证入口
- **THEN** 文档包含可定位的实现路径和验证命令，页面的正文引用有效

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

### Requirement: P22 案例删除联动

系统 SHALL 在诊断删除时同步写入其结构化案例的 `deletedAt`；案例列表 SHALL 排除 `deletedAt` 非空案例；SHALL NOT 删除或停用案例派生的知识文档、索引与向量。

#### Scenario: 删除诊断联动案例

- **WHEN** 诊断软删除且其结构化案例已存在
- **THEN** 案例 `deletedAt` 同步写入，案例库不再显示该案例

#### Scenario: 删除后继续检索案例知识

- **WHEN** 案例因诊断删除而隐藏
- **THEN** 案例派生的知识文档、索引和向量保持可用，聊天检索与引用行为不变

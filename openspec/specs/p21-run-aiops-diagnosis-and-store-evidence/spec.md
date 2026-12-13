# p21-run-aiops-diagnosis-and-store-evidence Specification

## Purpose
在Java与AgentScope工作台中提供Durable AIOps 诊断、证据链与报告，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P21 可恢复诊断与证据

系统 SHALL 先检索owner SOP，再发现启用的SearchLog MCP，AgentScope模型规划、真实查询、最多8次执行和2次重规划；逐行保存steps/audits/evidence/checkpoints/report links并重放持久SSE；模型报告失败提供基于真实证据且根因未知的中文fallback。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用可恢复诊断与证据
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

### Requirement: P21 验证与失败边界

系统 SHALL 在可恢复诊断与证据的输入校验、用户归属和外部失败边界返回明确结果，不伪造成功、日志、向量或来源；自动测试使用临时配置和外部边界桩，真实服务验收单独记录。

#### Scenario: 校验或依赖失败

- **WHEN** 输入无效、访问其他用户资源或对应必需依赖不可用
- **THEN** 系统通过统一错误或明确检查结果报告问题，保持用户隔离及正确持久状态

### Requirement: P21 可追溯交付

系统 SHALL 在docs/coverage.md提供本功能实现位置与可重复执行的验证入口。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅本功能的实现与验证入口
- **THEN** 文档包含可定位的实现路径和验证命令，页面的正文引用有效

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

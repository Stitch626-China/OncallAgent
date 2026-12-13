# p23-build-final-aiops-workspace Specification

## Purpose
在Java与AgentScope工作台中提供最终 AIOps 桌面工作区，采用统一HTTP/SSE协议。

## Requirements

### Requirement: P23 诊断桌面交互

系统 SHALL 提供活动告警选择、上下文诊断、持久历史、步骤/工具/证据/报告及案例页签；断流后通过持久API恢复，取消复用通用background job。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用诊断桌面交互
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

### Requirement: P23 验证与失败边界

系统 SHALL 在诊断桌面交互的输入校验、用户归属和外部失败边界返回明确结果，不伪造成功、日志、向量或来源；自动测试使用临时配置和外部边界桩，真实服务验收单独记录。

#### Scenario: 校验或依赖失败

- **WHEN** 输入无效、访问其他用户资源或对应必需依赖不可用
- **THEN** 系统通过统一错误或明确检查结果报告问题，保持用户隔离及正确持久状态

### Requirement: P23 可追溯交付

系统 SHALL 在docs/coverage.md提供本功能实现位置与可重复执行的验证入口。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅本功能的实现与验证入口
- **THEN** 文档包含可定位的实现路径和验证命令，页面的正文引用有效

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

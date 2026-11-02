# p16-manage-prompts-and-progressive-skills Specification

## Purpose
在Java与AgentScope工作台中提供用户 Prompt 与渐进式 Skill，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P16 Prompt及Skill

系统 SHALL 用户CRUD单选Prompt、上传标准SKILL.md、多选Skill；提示只注入Skill目录与描述，模型通过load_skill按需读取选中正文；删除时规整选择。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用Prompt及Skill
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

### Requirement: P16 验证与失败边界

系统 SHALL 在Prompt及Skill的输入校验、用户归属和外部失败边界返回明确结果，不伪造成功、日志、向量或来源；自动测试使用临时配置和外部边界桩，真实服务验收单独记录。

#### Scenario: 校验或依赖失败

- **WHEN** 输入无效、访问其他用户资源或对应必需依赖不可用
- **THEN** 系统通过统一错误或明确检查结果报告问题，保持用户隔离及正确持久状态

### Requirement: P16 可追溯交付

系统 SHALL 在docs/coverage.md提供本功能实现位置与可重复执行的验证入口。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅本功能的实现与验证入口
- **THEN** 文档包含可定位的实现路径和验证命令，页面的正文引用有效

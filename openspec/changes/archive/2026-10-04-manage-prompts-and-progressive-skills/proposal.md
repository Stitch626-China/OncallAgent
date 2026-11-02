## Why

用户 Prompt 与渐进式 Skill是Agent Java工作台的功能模块，提供Prompt及Skill。

## What Changes

用户CRUD单选Prompt、上传标准SKILL.md、多选Skill；提示只注入Skill目录与描述，模型通过load_skill按需读取选中正文；删除时规整选择。

## Capabilities

### New Capabilities

- `p16-manage-prompts-and-progressive-skills`：用户 Prompt 与渐进式 Skill。

### Modified Capabilities

无。

## Impact

用户CRUD单选Prompt、上传标准SKILL.md、多选Skill；提示只注入Skill目录与描述，模型通过load_skill按需读取选中正文；删除时规整选择。

实现：`agent/AssetService.java`、`agent/ChatService.java`。验证：Skill按需调用、配置及反馈。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

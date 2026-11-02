## Why

会话级记忆模式与上下文预算是Agent Java工作台的功能模块，提供记忆与预算。

## What Changes

支持manual、every_30_turns、context_70_percent；持久摘要与计数；调用前达到阈值压缩，95%阻止继续；原消息保留且压缩仅更新模型上下文。

## Capabilities

### New Capabilities

- `p17-add-session-memory-modes`：会话级记忆模式与上下文预算。

### Modified Capabilities

无。

## Impact

支持manual、every_30_turns、context_70_percent；持久摘要与计数；调用前达到阈值压缩，95%阻止继续；原消息保留且压缩仅更新模型上下文。

实现：`agent/ChatService.java`。验证：真实压缩并保留10条原消息。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

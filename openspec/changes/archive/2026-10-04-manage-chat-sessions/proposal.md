## Why

持久 Chat 会话是Agent Java工作台的功能模块，提供持久聊天。

## What Changes

SQLite保存会话与有序消息，支持列表创建详情追加清空删除；助手metadata保存引用、真实reasoning和工具审计关联。

## Capabilities

### New Capabilities

- `p14-manage-chat-sessions`：持久 Chat 会话。

### Modified Capabilities

无。

## Impact

SQLite保存会话与有序消息，支持列表创建详情追加清空删除；助手metadata保存引用、真实reasoning和工具审计关联。

实现：`agent/ChatService.java`。验证：消息序列、清空删除和重启恢复。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

## Why

Agentic RAG Chat、SSE 与工具审计是Agent Java工作台的功能模块，提供Agentic RAG与审计。

## What Changes

AgentScope ReActAgent自主决定调用knowledge_retrieval和get_current_time；最终正文按Unicode字符发content.delta，完成一次，失败不保存半个助手消息；工具生命周期持久审计。

## Capabilities

### New Capabilities

- `p15-stream-agentic-rag-chat-and-audit-tools`：Agentic RAG Chat、SSE 与工具审计。

### Modified Capabilities

无。

## Impact

AgentScope ReActAgent自主决定调用knowledge_retrieval和get_current_time；最终正文按Unicode字符发content.delta，完成一次，失败不保存半个助手消息；工具生命周期持久审计。

实现：`agent/ChatService.java`、`agent/AuditedTool.java`。验证：真实普通问答/RAG/时间、跨轮引用。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

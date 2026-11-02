## Why

用户级真实 MCP 连接与工具治理是Agent Java工作台的功能模块，提供真实MCP。

## What Changes

用户CRUD MCP连接、SSE/Streamable HTTP、超时重试、启停和持久lastCheck；通过AgentScope MCP客户端initialize/list/call发现真实工具，仅当前用户启用目录进入Agent，同名冲突显式失败。

## Capabilities

### New Capabilities

- `p18-manage-real-mcp-connections-and-tools`：用户级真实 MCP 连接与工具治理。

### Modified Capabilities

无。

## Impact

用户CRUD MCP连接、SSE/Streamable HTTP、超时重试、启停和持久lastCheck；通过AgentScope MCP客户端initialize/list/call发现真实工具，仅当前用户启用目录进入Agent，同名冲突显式失败。

实现：`mcp/McpService.java`、`agent/AuditedTool.java`。验证：真实发现19工具及时间转换。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

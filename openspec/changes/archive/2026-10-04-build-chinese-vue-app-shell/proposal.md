## Why

中文桌面 Vue 工作台壳是Agent Java工作台的功能模块，提供中文工作台。

## What Changes

提供登录注册和中文Chat、知识库、智能诊断、MCP导航；认证过期清理受保护客户端状态，服务端数据保持持久。

## Capabilities

### New Capabilities

- `p08-build-chinese-vue-app-shell`：中文桌面 Vue 工作台壳。

### Modified Capabilities

无。

## Impact

提供登录注册和中文Chat、知识库、智能诊断、MCP导航；认证过期清理受保护客户端状态，服务端数据保持持久。

实现：`apps/frontend/src/layouts`、`apps/frontend/src/router`、`apps/frontend/src/views`。验证：桌面浏览器、路由及83项前端测试。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

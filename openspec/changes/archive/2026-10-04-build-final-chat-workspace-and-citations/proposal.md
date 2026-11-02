## Why

最终 Chat 工作区、引用与打字机是Agent Java工作台的功能模块，提供聊天桌面交互。

## What Changes

会话左栏、单独滚动transcript、配置抽屉与composer固定；正文约28ms顺序显示并与complete对账；每轮引用隔离，引用阶段排名可见并支持安全Markdown及反馈。

## Capabilities

### New Capabilities

- `p19-build-final-chat-workspace-and-citations`：最终 Chat 工作区、引用与打字机。

### Modified Capabilities

无。

## Impact

会话左栏、单独滚动transcript、配置抽屉与composer固定；正文约28ms顺序显示并与complete对账；每轮引用隔离，引用阶段排名可见并支持安全Markdown及反馈。

实现：`apps/frontend/src/views/ChatView.vue`、`apps/frontend/src/stores/chat.ts`。验证：IME、28ms timer、引用及桌面截图。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

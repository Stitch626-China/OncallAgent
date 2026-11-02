## Why

最终 AIOps 桌面工作区是Agent Java工作台的功能模块，提供诊断桌面交互。

## What Changes

提供活动告警选择、上下文诊断、持久历史、步骤/工具/证据/报告及案例页签；断流后通过持久API恢复，取消复用通用background job。

## Capabilities

### New Capabilities

- `p23-build-final-aiops-workspace`：最终 AIOps 桌面工作区。

### Modified Capabilities

无。

## Impact

提供活动告警选择、上下文诊断、持久历史、步骤/工具/证据/报告及案例页签；断流后通过持久API恢复，取消复用通用background job。

实现：`apps/frontend/src/views/AiopsView.vue`、`apps/frontend/src/stores/aiops.ts`。验证：历史恢复、证据报告与案例浏览器验收。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

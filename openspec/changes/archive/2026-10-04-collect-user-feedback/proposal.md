## Why

统一结构化用户反馈是Agent Java工作台的功能模块，提供统一反馈。

## What Changes

对assistant、对应引用、diagnostic step/report提供正负及说明反馈；校验目标归属和引用真实性，同一用户目标subject幂等upsert，并支持查询删除。

## Capabilities

### New Capabilities

- `p24-collect-user-feedback`：统一结构化用户反馈。

### Modified Capabilities

无。

## Impact

对assistant、对应引用、diagnostic step/report提供正负及说明反馈；校验目标归属和引用真实性，同一用户目标subject幂等upsert，并支持查询删除。

实现：`feedback/FeedbackService.java`、`apps/frontend/src/components/UserFeedbackControl.vue`。验证：真实反馈及双用户负例。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

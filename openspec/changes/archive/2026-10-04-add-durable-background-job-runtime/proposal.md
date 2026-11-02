## Why

Durable Background Job Runtime是Agent Java工作台的功能模块，提供持久任务运行时。

## What Changes

SQLite持久排队、CAS领取、lease和heartbeat；最多3次尝试、指数退避上限30秒；取消、timeout、重启恢复和单调序列事件不能依赖SSE连接存活。

## Capabilities

### New Capabilities

- `p09-add-durable-background-job-runtime`：Durable Background Job Runtime。

### Modified Capabilities

无。

## Impact

SQLite持久排队、CAS领取、lease和heartbeat；最多3次尝试、指数退避上限30秒；取消、timeout、重启恢复和单调序列事件不能依赖SSE连接存活。

实现：`jobs/JobRuntime.java`、`src/main/resources/db/migration/V2.sql`。验证：重试、取消、过期恢复及耗尽事件。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

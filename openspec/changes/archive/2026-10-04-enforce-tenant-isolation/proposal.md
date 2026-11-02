## Why

Authorization 与 tenant 隔离基线是Agent Java工作台的功能模块，提供用户隔离。

## What Changes

认证用户作为本地tenant；API与资源查询固定owner；跨用户get/list/update/delete和向量过滤都不能扩大访问范围。

## Capabilities

### New Capabilities

- `p05-enforce-tenant-isolation`：Authorization 与 tenant 隔离基线。

### Modified Capabilities

无。

## Impact

认证用户作为本地tenant；API与资源查询固定owner；跨用户get/list/update/delete和向量过滤都不能扩大访问范围。

实现：`store/Store.java`、`knowledge/VectorStore.java`、`api/RequestFilter.java`。验证：17类资源双用户负例。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

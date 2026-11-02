## Why

SQLite 版本化迁移与 Repository 基础是Agent Java工作台的功能模块，提供SQLite迁移与存储。

## What Changes

按版本事务执行SQL迁移，启用WAL、外键和busy timeout；参数化Repository读取、更新、删除都固定owner scope。

## Capabilities

### New Capabilities

- `p03-setup-sqlite-repository-foundation`：SQLite 版本化迁移与 Repository 基础。

### Modified Capabilities

无。

## Impact

按版本事务执行SQL迁移，启用WAL、外键和busy timeout；参数化Repository读取、更新、删除都固定owner scope。

实现：`store/Store.java`、`src/main/resources/db/migration`。验证：fresh SQLite及重启持久化。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

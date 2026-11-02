## Why

持久文档索引流水线是Agent Java工作台的功能模块，提供持久索引。

## What Changes

上传仅保存文档；显式创建index task并入队；切分、分批Embedding、删除旧向量、一次批量Milvus插入及SQLite落库保序，失败可重试而不能标记成功。

## Capabilities

### New Capabilities

- `p11-run-durable-document-indexing`：持久文档索引流水线。

### Modified Capabilities

无。

## Impact

上传仅保存文档；显式创建index task并入队；切分、分批Embedding、删除旧向量、一次批量Milvus插入及SQLite落库保序，失败可重试而不能标记成功。

实现：`knowledge/KnowledgeService.java`、`jobs/JobRuntime.java`。验证：真实MD/PDF索引、批量Embedding。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

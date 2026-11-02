## Why

Readiness、可观测性与本地运维交付是Agent Java工作台的功能模块，提供可观测性与运维。

## What Changes

health仅证明HTTP存活；ready/config/check真实检查SQLite/Milvus/Qwen/MCP并返回各项延迟，配置无效先失败；JSON completion和任务日志只记录ID/状态/分类，轻量JSON metrics不冒称Prometheus格式。

## Capabilities

### New Capabilities

- `p26-complete-runtime-readiness-observability-and-operations`：Readiness、可观测性与本地运维交付。

### Modified Capabilities

无。

## Impact

health仅证明HTTP存活；ready/config/check真实检查SQLite/Milvus/Qwen/MCP并返回各项延迟，配置无效先失败；JSON completion和任务日志只记录ID/状态/分类，轻量JSON metrics不冒称Prometheus格式。

实现：`api/RequestFilter.java`、`api/ApiController.java`、`scripts/start-local.sh`。验证：真实ready/config/check、日志及启动器。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

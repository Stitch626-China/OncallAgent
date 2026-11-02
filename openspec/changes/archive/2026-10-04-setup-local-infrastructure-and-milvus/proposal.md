## Why

本地基础设施与 Milvus 向量边界是Agent Java工作台的功能模块，提供本地基础设施。

## What Changes

Compose提供etcd、MinIO、Milvus、Attu、Alertmanager；Java在主机运行；显式创建、索引、加载独立集合并固定owner/tenant/kb过滤。

## Capabilities

### New Capabilities

- `p07-setup-local-infrastructure-and-milvus`：本地基础设施与 Milvus 向量边界。

### Modified Capabilities

无。

## Impact

Compose提供etcd、MinIO、Milvus、Attu、Alertmanager；Java在主机运行；显式创建、索引、加载独立集合并固定owner/tenant/kb过滤。

实现：`infra/compose.yaml`、`knowledge/VectorStore.java`。验证：Compose配置、真实Milvus。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

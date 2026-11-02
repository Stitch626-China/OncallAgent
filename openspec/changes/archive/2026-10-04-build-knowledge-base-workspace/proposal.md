## Why

最终知识库桌面工作区是Agent Java工作台的功能模块，提供知识库页面。

## What Changes

提供文档上传策略配置、显式索引任务、状态轮询、失败重试及重建；列表与详情分片预览在工作区内滚动并提供删除确认。

## Capabilities

### New Capabilities

- `p13-build-knowledge-base-workspace`：最终知识库桌面工作区。

### Modified Capabilities

无。

## Impact

提供文档上传策略配置、显式索引任务、状态轮询、失败重试及重建；列表与详情分片预览在工作区内滚动并提供删除确认。

实现：`apps/frontend/src/views/KnowledgeView.vue`、`apps/frontend/src/components/KnowledgeUpload.vue`。验证：列表、搜索、预览、索引桌面验收。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

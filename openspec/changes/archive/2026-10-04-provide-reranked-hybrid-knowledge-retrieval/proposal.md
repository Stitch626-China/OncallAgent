## Why

混合召回、RRF 与真实 Rerank是Agent Java工作台的功能模块，提供混合检索。

## What Changes

校验query/topK和受限filters；并行向量与BM25L正IDF召回，中文单字及双字token，RRF k=60确定性融合最多20候选，真实rerank返回最多5条及全部阶段排名分数。

## Capabilities

### New Capabilities

- `p12-provide-reranked-hybrid-knowledge-retrieval`：混合召回、RRF 与真实 Rerank。

### Modified Capabilities

无。

## Impact

校验query/topK和受限filters；并行向量与BM25L正IDF召回，中文单字及双字token，RRF k=60确定性融合最多20候选，真实rerank返回最多5条及全部阶段排名分数。

实现：`knowledge/KnowledgeService.java`、`agent/ChatService.java`。验证：阶段rank/score、过滤、真实rerank。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

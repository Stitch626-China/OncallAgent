## Context

`KnowledgeService.retrieveWithSkipped` 并行召回向量与词法候选：向量结果来自 Milvus（最多 20 条），词法结果来自 FTS5 trigram（过滤后连续编号 1..N）。融合阶段对向量结果逐条检查分片存在性、`documentIds` 与 metadata 过滤条件，跳过的命中不进入 `fused`；当前代码使用原始循环下标 `i + 1` 写入 `vectorRank` 和 RRF 权重 `1/(60 + i + 1)`，一旦前序命中被过滤，后续候选名次与权重出现空洞且偏移。

## Goals / Non-Goals

**Goals:**

- 过滤后的向量候选 `vectorRank` 从 1 连续编号，RRF 向量权重使用重新编号后的名次。
- 与词法路径过滤后连续编号语义一致，保证 `vectorRank`/`rrfScore` 可预测。
- 不改变 `vectorScore`、候选上限、Rerank、`topK` 与响应字段形状。

**Non-Goals:**

- 不改变 Milvus 查询与 `topK`、不改变 RRF k=60 常量、不调整 rerank 逻辑。
- 不处理词法 metadata 截断问题（backlog 另一项）。
- 不改变文档删除后跳过的语义。

## Decisions

### 1. 过滤后使用独立计数器重新编号

向量循环维护 `int vectorRank = 0`，仅当命中通过分片存在性、`documentIds` 与 metadata 检查后执行 `vectorRank++`，并写入：

- `vectorRank`
- `vectorScore`
- `rrfScore = 1.0 / (60 + vectorRank)`

备选“保留原始索引并在规格中记录真实名次”被否决：`bm25Rank` 已在过滤后重排，保留向量原始下标会让两路名次口径不一致，也继续产生空洞。备选“先过滤为列表再按下标遍历”与计数器等价，但计数器少一次分配且改动更小。

### 2. 向量与词法权重累加不变

同一 chunk 同时被向量与词法保留时，词法循环继续通过 `computeIfAbsent` 合并并累加 `1/(60 + bm25Rank)`；向量侧改动仅影响其自身名次与初始权重。`rrfScore` 排序、前 20 截断与 rerank 不变。

## Risks / Trade-offs

- [过滤场景下 `vectorRank`/`rrfScore` 数值变化] → 属于修正后的预期行为；现有无过滤用例名次不变，新增回归测试覆盖空洞消除。
- [同 chunk 重复出现在向量结果] → 现有逻辑按 chunkId 覆盖，本次保持相同行为；Milvus 主键唯一性保证正常情况下不重复。

## Migration Plan

- 纯代码与规格修正，无数据迁移；部署后立即生效。
- 验证顺序：`mvn -q test` → `bash scripts/check.sh`。

## Why

`KnowledgeService.retrieveWithSkipped` 的向量融合循环直接使用 Milvus 返回列表下标作为 `vectorRank` 与 RRF 权重。命中因 metadata 过滤、documentIds 不匹配或分片不存在被跳过时，后续保留命中仍沿用过滤前下标，`vectorRank` 出现空洞（如 2、5），RRF 向量权重也被过滤项占用的名次影响；这与词法路径过滤后连续编号 1..N 的行为不一致。

## What Changes

- 向量融合在过滤后按保留候选重新编号 `vectorRank` 1..N，RRF 向量权重同步按新名次 `1/(60+vectorRank)` 计算，`vectorScore` 与其余流程不变。
- 新增回归测试：向量结果夹杂 metadata 不匹配、documentIds 不匹配与不存在的分片时，保留候选名次连续且 `rrfScore` 按新名次计算。
- 同步 P12 混合检索规格、架构与覆盖文档、changelog 与 backlog。

## Capabilities

### New Capabilities

- `p31-continuous-vector-rank`: 向量召回过滤后名次连续性、RRF 权重与响应字段边界。

### Modified Capabilities

- `p12-provide-reranked-hybrid-knowledge-retrieval`: 混合检索的向量名次在过滤后重新编号并参与 RRF。

## Impact

- 后端：`KnowledgeService.retrieveWithSkipped` 向量融合循环。
- 接口与数据：响应字段与格式不变，仅过滤场景下 `vectorRank` 与 `rrfScore` 数值修正；无数据库迁移。
- 契约与前端：不变。
- 文档：`docs/architecture.md`、`docs/coverage.md`、`docs/changelog.md`、`docs/backlog.md`。

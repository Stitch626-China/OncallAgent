# p32-lexical-metadata-pushdown Specification

## Purpose
在Java与AgentScope工作台中提供FTS5词法查询metadata条件下推与候选上限规格约束，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P32 词法 metadata 过滤不截断

系统 SHALL 在 FTS5 词法查询 SQL 内完成 metadata 过滤，再按 `bm25()` 取候选上限 20；metadata 键值 SHALL 按 JSON 类型与值精确匹配，`owner / kb / documentIds` 过滤与响应字段保持不变。

#### Scenario: 高选择性 metadata 不漏召回

- **WHEN** 满足 metadata 过滤的目标分片在全部 FTS5 命中中排名位于第 50 名之后，且前 50 名均不匹配 metadata
- **THEN** 系统仍返回目标分片，且其 `bm25Rank` 从 1 开始连续编号

#### Scenario: metadata 类型精确匹配

- **WHEN** metadata 过滤包含字符串、整数或布尔键值
- **THEN** 只有对应键的 JSON 类型与值均相等的分片进入词法候选，数值与布尔值不互相误匹配

#### Scenario: 候选上限与 RRF 不变

- **WHEN** metadata 过滤后存在超过 20 条匹配分片
- **THEN** 词法候选仍限制为 20 条，按其过滤后顺序编号 `bm25Rank` 1..20 并参与 RRF 融合

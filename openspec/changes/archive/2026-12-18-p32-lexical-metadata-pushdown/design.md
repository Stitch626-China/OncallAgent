## Context

FTS5 trigram 词法召回 SQL 已在数据库内过滤 `owner / kb / documentIds`，并以 `ORDER BY bm25(knowledge_chunks_fts), c.id LIMIT 20` 返回候选。但 metadata 过滤当前仍在 Java 侧完成，为缓解选择性过滤导致的候选不足，代码在 metadata 非空时把 SQL 上限提高到 50 再内存过滤截到 20：若高排名命中均不匹配 metadata，排在 50 之后的目标分片仍会漏召回，且过滤后名次重排为 1..N。

`knowledge_chunks.metadata` 是以 JSON 文本存储的分片 metadata；`KnowledgeRetrievalFilters.metadata` 契约为 `Record<string, string | number | boolean>`，语义为键值精确匹配（与现有 `matchesMetadata` 的 `Objects.equals` 一致）。项目 SQLite 3.50 内置 JSON1 与 FTS5，无需新依赖或迁移。

## Goals / Non-Goals

**Goals:**

- metadata 条件在 SQL 内过滤后再取 bm25 前 20，彻底消除 50 条预取截断漏召回。
- 字符串、整数、浮点、布尔键值与既有 Java 过滤语义一致；条件通过绑定参数构建，避免 SQL 注入。
- 短查询无有效短语时继续走原内存 BM25L 回退路径；响应字段、RRF、rerank、topK 不变。

**Non-Goals:**

- 不改词法分词、匹配表达式或向量召回。
- 不修改 `bm25Rank` 由 1 连续编号的既有语义（过滤后重排）。
- 不为 metadata 建额外 SQL 索引或迁移。

## Decisions

### 1. 使用 `json_each` 相关子查询下推 metadata 条件

每个过滤项构造：

```sql
AND EXISTS (
  SELECT 1 FROM json_each(c.metadata) AS m
  WHERE m.key = ? AND m.type = ?
  [AND m.value = ?]
)
```

- 相比 `json_extract(c.metadata, '$.key') = ?`，`json_each` 无需拼接 JSON path，避免 key 含点号、引号等字符时的转义与注入风险。
- 绑定 `m.key` 与 `m.type` 保证类型精确：JSON 布尔 `true`/`false` 分别以 `type='true'|'false'` 匹配（不再比较 value），字符串以 `type='text'` + 值匹配，整数/浮点分别以 `type='integer'|'real'` + 值匹配；避免 JSON `1` 与 `true`、`3` 与 `3.0` 在既有 `Objects.equals` 语义下误匹配。
- 多个过滤项用多个 `EXISTS ... AND` 组合，对应原 Java `allMatch`。

### 2. 候选上限收敛为固定 20

metadata 条件进入 SQL 后，`ORDER BY bm25(...), c.id LIMIT 20` 直接作用于过滤后的候选集，无需 `metadata.isEmpty() ? 20 : 50` 分支。Java 侧 `matchesMetadata` 保留作为兜底；若 metadata 含非契约类型（如对象、数组或 null），对应过滤项暂未下推，仍沿用 50 条预取与内存过滤，避免改变边缘行为。

### 3. 词法回退路径保持

`matchExpression(query)` 为空时仍执行原 `SELECT * FROM knowledge_chunks` 内存过滤与 BM25L；P30 规格已明确短查询回退例外。本次只改 FTS5 `MATCH` 路径。

## Risks / Trade-offs

- [每行 metadata 需解析 JSON] → 仅对通过 FTS MATCH 与 owner/kb/document 过滤的候选执行，metadata 通常很小；换取消除截断漏召回与固定 20 上限。
- [JSON 数值类型差异] → 通过 `m.type` 约束整数/浮点为独立类型，与 Jackson 解码后的 `Objects.equals` 一致；测试覆盖字符串、整数、布尔组合过滤。
- [数据中 metadata 非 JSON] → `json_valid` 未约束 `knowledge_chunks.metadata`，非法 JSON 会在 `json_each` 抛错；分片 metadata 均由 `encode()` 写入，正常路径可控，不额外吞错。

## Migration Plan

- 无数据库迁移；纯查询构造调整，部署即生效。
- 验证顺序：`mvn -q test` → `bash scripts/check.sh`。

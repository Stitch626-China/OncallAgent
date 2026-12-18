## Why

`KnowledgeService.lexical` 在 metadata 过滤非空时先按 FTS5 `bm25()` 取前 50 条，再在内存中逐条过滤 metadata 并截到 20 条。metadata 选择性高时，排名 50 之后但满足过滤条件的命中会被截断漏召回，返回候选少于 20；同时过滤后名次被重排为 1..N，与 SQL 未过滤名次不一致。

## What Changes

- metadata 过滤下推 SQL：对每个过滤项追加 `EXISTS (SELECT 1 FROM json_each(c.metadata) ...)`，按 key、JSON 类型与值精确匹配，布尔值按 `true`/`false` 类型匹配，字符串与数值按绑定参数比较。
- FTS5 词法查询统一在 SQL 内完成 owner / kb / documentIds / metadata 过滤后 `ORDER BY bm25() LIMIT 20`，不再依赖 50 条预取，`bm25Rank` 对过滤后候选连续编号 1..N。
- 保留 Java 侧 `matchesMetadata` 作为兜底；非标量/不支持类型仍回退原 50 条预取与内存过滤，不静默改变旧行为。
- 新增回归测试：构造 60 条高排名但不匹配 metadata 的分片与 1 条目标分片，验证目标分片仍被召回、名次为 1 且 RRF 权重正确；覆盖字符串、数字、布尔 metadata 类型。
- 同步 P12 混合检索规格、架构与覆盖文档、changelog 与 backlog。

## Capabilities

### New Capabilities

- `p32-lexical-metadata-pushdown`: 词法召回 metadata 条件下推、无截断漏召回与类型精确匹配。

### Modified Capabilities

- `p12-provide-reranked-hybrid-knowledge-retrieval`: 混合检索词法分支在 SQLite 内完成 owner/kb/document/metadata 过滤后再限制 20 候选。

## Impact

- 后端：`KnowledgeService.lexical` 的 FTS5 查询与 metadata 条件构造。
- 接口与数据：响应字段与格式不变；仅 metadata 过滤场景下召回补齐、`bm25Rank`/`rrfScore` 对过滤后候选连续编号；无数据库迁移。
- 契约与前端：不变。
- 文档：`docs/architecture.md`、`docs/coverage.md`、`docs/changelog.md`、`docs/backlog.md`。

## Why

当前词法召回并不存在索引：`KnowledgeService.retrieveWithSkipped` 每次检索都执行 `SELECT * FROM knowledge_chunks WHERE owner=? AND kb=?` 把全部正文拉进内存，再由 `bm25()` 对每个查询词项全量扫描一遍算 tf/df。复杂度为 O(分片数 × 词项数)，且全表正文进入 JVM 堆；分片规模增长后，检索耗时与内存会线性劣化，而 Milvus 侧早已是持久化 HNSW 索引。

需要把词法召回升级为 SQLite 内置 FTS5 持久化倒排索引，采用 trigram 分词器适配中文子串检索，使检索从"每次现算"变为"查索引"，并删除全量加载路径。

## What Changes

- 新增 `V5.sql`：创建 FTS5 外部内容表 `knowledge_chunks_fts`（`content='knowledge_chunks'`、`content_rowid='rowid'`、`tokenize='trigram'`），仅保存倒排索引，正文仍以 `knowledge_chunks` 为唯一事实源。
- 新增 `AFTER INSERT` 与 `AFTER DELETE` 触发器：分片落库与删除自动同步词法索引，不新增 Java 写入路径，不复制正文。
- `V5.sql` 末尾执行 FTS5 `'rebuild'`，把存量分片一次性灌入索引。
- `Store` 迁移执行器：版本列表由硬编码 `i <= 4` 改为扫描 `classpath*:db/migration/V*.sql` 并按版本号升序执行；语句切分改为感知 `BEGIN ... END`，避免触发器 DDL 被 `;` 切碎（backlog #4 的迁移扫描项同步收敛）。
- 检索改造：词法分支改为单条 `MATCH` 查询 + `JOIN knowledge_chunks` 过滤 `owner / kb / document_id`，`ORDER BY bm25() LIMIT 20`，`-bm25()` 转正分；不再加载全量分片。
- 中文分词策略变化：由"单字 + 双字 token 的 BM25L"变为"trigram 子串 BM25"；查询按标点/空白切分为短语，仅保留长度 ≥ 3 的短语，全部短语过短时回退现有内存 BM25L，保证短查询不丢召回。
- RRF（k=60）、rerank、返回字段 `vectorRank / vectorScore / bm25Rank / bm25Score / rerankScore` 与接口契约保持不变；BM25 分数尺度变化不影响融合，因为 RRF 只使用名次。

## Capabilities

### New Capabilities

- `p30-add-fts5-trigram-lexical-index`: 词法索引的持久化形态、trigram 分词语义、索引同步与重建、检索过滤与短查询回退。

### Modified Capabilities

- `p12-provide-reranked-hybrid-knowledge-retrieval`: 词法召回由内存 BM25L 改为 FTS5 trigram 索引，其余融合与精排不变。
- `p11-run-durable-document-indexing`: 分片落库与删除需同步维护词法索引，重建索引不得残留旧词法条目。

## Impact

- 后端：`src/main/resources/db/migration/V5.sql`、`Store` 迁移执行器、`KnowledgeService` 检索与词法分支。
- 数据：新增 FTS5 影子表（`knowledge_chunks_fts_*`）与两个触发器；正文不复制，索引体积约为正文 3 倍；不改 `knowledge_chunks` 结构。
- 契约与前端：无接口变化，`packages/api-contracts` 与 `openapi.json` 不改。
- 文档：`docs/architecture.md` 检索描述、`docs/coverage.md` 实现与验证入口、`docs/changelog.md`、`docs/backlog.md` 迁移扫描项。
- 已知行为变化：中文由分词匹配变为子串匹配；`bm25Score` 数值量级与 `bm25()` 公式系数（k1=1.2、b=0.75）不同，仅影响展示与排序名次，不影响 RRF 结果规模。

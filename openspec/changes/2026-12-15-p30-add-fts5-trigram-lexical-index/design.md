## Context

`knowledge_chunks(id TEXT PRIMARY KEY, owner, kb, document_id, content, source, metadata)` 是分片正文的唯一事实源；Milvus 只保存向量与过滤字段。检索入口 `KnowledgeService.retrieveWithSkipped` 并行执行两路召回：向量走 `vectorStore.search`（HNSW，topK 20），词法走 `KnowledgeService.bm25`（全表正文入内存，逐词项全量算 df/idf/tf），再按 RRF k=60 融合前 20 个候选，最后 Qwen rerank 取 topK（≤5）。

迁移由 `Store` 构造函数顺序执行 `V1..V4`，每条以 `sql.split(";")` 切分后在事务内执行，版本记录在 `schema_migrations`。项目依赖 `org.xerial:sqlite-jdbc 3.50.3.0`，内置 FTS5（含 trigram 分词器），无需新增依赖。

## Goals / Non-Goals

**Goals:**

- 词法召回改为持久化倒排索引查询，检索路径不再加载全量分片正文。
- 索引随分片写入/删除自动同步，支持一次性重建，重复迁移幂等。
- 中文可检索：trigram 子串匹配覆盖 3 字及以上短语；短查询保留现有召回能力。
- owner / kb / document_id 过滤下推数据库，越权数据不可见。
- 检索响应字段与 RRF、rerank 行为不变。

**Non-Goals:**

- 不改接口契约、OpenAPI 与前端。
- 不改向量侧、RRF 权重、rerank 模型或 topK 上限。
- 不引入外部分词器、不引入新依赖、不改 `knowledge_chunks` 表结构。
- 不实现词法索引的后台重建任务与运维开关；重建只在迁移时执行。

## Decisions

### 1. FTS5 外部内容表 + trigram 分词器

```sql
CREATE VIRTUAL TABLE knowledge_chunks_fts USING fts5(
  content,
  content='knowledge_chunks',
  content_rowid='rowid',
  tokenize='trigram'
);
```

- `content=` 外部内容模式：影子表只存倒排索引，正文不复制，避免大字段双写。
- `tokenize='trigram'`：按 3 个连续 Unicode 字符建索引，中文无需分词器即可子串命中；大小写默认折叠。
- 备选 `unicode61`：不切分连续汉字，中文整段被当成一个词，必须依赖应用层预分词或自定义分词器，被否决。
- 备选应用层预分词写入索引列：`snippet()` 失效且索引内容不再是原文，被否决。

已知语义变化：查询被当作短语做子串匹配，等价于"包含该连续字符序列"，而非按词命中。对中文短文本检索是可接受且更可预测的行为，记录在提案 Impact 中。

### 2. 触发器同步，而非新增 Java 写入路径

```sql
CREATE TRIGGER knowledge_chunks_fts_ai AFTER INSERT ON knowledge_chunks BEGIN
  INSERT INTO knowledge_chunks_fts(rowid, content) VALUES (new.rowid, new.content);
END;
CREATE TRIGGER knowledge_chunks_fts_ad AFTER DELETE ON knowledge_chunks BEGIN
  INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts, rowid, content)
  VALUES ('delete', old.rowid, old.content);
END;
```

- 分片写入仅两处（`KnowledgeService.index` 的 delete+insert、`KnowledgeService.delete` 的按文档删除），触发器让两条路径都无需改动业务代码，也无法被遗漏。
- 不建 UPDATE 触发器：当前没有任何 `UPDATE knowledge_chunks` 路径（已核对），正文只在重建索引时整体删后重建。
- 备选 Java 显式维护：`'delete'` 命令需要先查出旧 rowid 与旧正文，比触发器多三处易错代码，被否决。

### 3. 迁移执行器需感知 BEGIN ... END

现有 `sql.split(";")` 会把触发器函数体拆成两段（`... BEGIN INSERT ...` 与 ` END`），导致迁移失败。改造为按 `;` 切分后累计 `BEGIN`/`END` 关键词深度，深度回到 0 才视为一条完整语句。

- 版本列表改为扫描 `classpath*:db/migration/V*.sql`：`PathMatchingResourcePatternResolver` 同时支持目录与 jar 内条目，按文件名 `V(\d+).sql` 解析版本号并用 `TreeMap` 升序执行，重复版本号直接报错。新增迁移不再需要改 Java 代码。
- 备选显式 `List.of(1..5)`：每加一个迁移都要改代码，已否决。
- 按 classpath 目录自动扫描已在本次落地；`BackendTest` 拆分仍留在 backlog。

### 4. 重建与幂等

`V5.sql` 末尾执行：

```sql
INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES ('rebuild');
```

- 外部内容表创建后不会自动索引存量行，必须显式 rebuild；这是一次性代价，随迁移事务提交。
- 仅当 `schema_migrations` 无版本 5 时执行，重复启动不重复 rebuild。
- 回滚路径：删除两个触发器与虚拟表即可回到内存 BM25L，`knowledge_chunks` 与向量不受影响。

### 5. 检索 SQL 形态

```sql
SELECT c.id, c.content, c.document_id, c.metadata, c.source, -bm25(f) AS bm25Score
FROM knowledge_chunks_fts f
JOIN knowledge_chunks c ON c.rowid = f.rowid
WHERE f MATCH ? AND c.owner = ? AND c.kb = ?
  [AND c.document_id IN (...)]
ORDER BY bm25(f) LIMIT ?
```

- 所有过滤条件放在 `JOIN` 后的基表列上，单一过滤来源，避免 FTS 表冗余 `UNINDEXED` 列与实际数据不一致。
- `bm25()` 返回负值且越小越优，取负号后与现契约"分数越大越优"一致；`ORDER BY` 用原函数升序。
- 词法候选上限 20，与现有 `Math.min(20, bm.size())` 一致。
- 候选正文只按命中 rowid 批量取回（≤20 行，带 metadata 过滤时取 50 再过滤），替代原全表加载。

### 6. 查询归一化与短查询回退

trigram 要求短语至少 3 个字符才产生词元，因此：

- 用 `[\\p{IsHan}]|[a-zA-Z0-9_]+` 正则提取连续片段，非字母数字汉字字符（含标点、空白）作为分隔符。
- 仅保留长度 ≥ 3 的片段，每个片段加双引号后以空格连接，形成 FTS5 隐式 AND 的 `MATCH` 表达式；引号转义为 `""`。
- 若没有一个片段达到 3 字符（例如查询"日志"、"磁盘"），回退现有 `KnowledgeService.bm25` 内存实现，保证与今天一致的召回；该路径仅在短查询触发。
- 备选 `LIKE '%q%'` 回退：短查询无可用排序依据，质量低于现有 BM25L，被否决。

### 7. 融合与契约不变

RRF 只使用两路名次 `1/(60+rank)`，BM25 分数尺度变化不影响融合结果；`vectorRank / vectorScore / bm25Rank / bm25Score` 字段继续填充，`bm25Score` 语义为"越大越相关"。契约、OpenAPI、前端零改动。

## Risks / Trade-offs

- [中文子串语义变化] → 3 字及以上子串命中更可预测，2 字查询由回退路径兜底；在 `docs/architecture.md` 明确记录，测试覆盖两类查询。
- [索引体积约为正文 3 倍] → 换取检索不再全表扫描；单文档 ≤ 10MB、分片数受切分配置约束，可接受。
- [触发器与迁移切分耦合] → 迁移执行器补 BEGIN/END 感知并加单测，防止 V5 被切碎。
- [迁移期 rebuild 长事务] → 一次性执行，仅存量分片多时耗时；失败则整版本回滚，不写入 `schema_migrations`，重启重试。
- [metadata 过滤在候选集上执行] → 选择性极高的 metadata 可能使候选少于 20；带 metadata 过滤时将词法候选上限提高到 50 缓解，行为与现实现（过滤后损失候选）一致。
- [外部内容表与基表 rowid 绑定] → 分片必须经触发器写入；任何绕过触发器的直接 SQL 写入会导致索引缺失，运维文档需说明用 rebuild 修复。

## Migration Plan

- 部署即迁移：启动时执行 `V5.sql`（建表、建触发器、rebuild），记录版本 5。
- 旧数据无需预处理，rebuild 自动覆盖存量分片。
- 回退：删除触发器与 `knowledge_chunks_fts`（及其影子表），回退到内存 BM25L；向量与正文不受影响。
- 验证顺序：`mvn -q test` → `bash scripts/check.sh`。

## Open Questions

- 是否需要运维级"重建词法索引"命令（当前只能重启迁移或手工执行 rebuild）；本次按非目标处理，如需要单独立项。

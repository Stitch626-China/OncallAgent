## 1. 迁移与词法索引

- [x] 1.1 新增 `src/main/resources/db/migration/V5.sql`：创建 `knowledge_chunks_fts`（`content='knowledge_chunks'`、`content_rowid='rowid'`、`tokenize='trigram'`）
- [x] 1.2 在 `V5.sql` 增加 `AFTER INSERT` 与 `AFTER DELETE` 触发器，同步分片写入与删除
- [x] 1.3 在 `V5.sql` 末尾执行 `INSERT INTO knowledge_chunks_fts(knowledge_chunks_fts) VALUES('rebuild')`
- [x] 1.4 `Store` 迁移改为扫描 `classpath*:db/migration/V*.sql` 并按版本号升序执行，删除硬编码版本列表；语句切分支持 `BEGIN ... END` 复合语句
- [x] 1.5 补充迁移单测：触发器两条语句完整执行、重复启动不重复 rebuild、`schema_migrations` 记录版本 5（触发器切分与空片段用例已随 1.4 落地）

## 2. 检索改造

- [x] 2.1 新增词法查询方法：`MATCH` + `JOIN knowledge_chunks` 过滤 `owner/kb/document_id`，`ORDER BY bm25() LIMIT 20`，返回候选与 `-bm25()` 分数
- [x] 2.2 新增查询归一化：按汉字/字母数字片段切分，保留长度 ≥ 3 的短语并以双引号转义拼接 `MATCH` 表达式
- [x] 2.3 无有效短语时回退现有内存 `bm25`，保持短查询召回
- [x] 2.4 `retrieveWithSkipped` 移除 `SELECT * FROM knowledge_chunks` 全量加载，仅按候选 rowid 批量取分片
- [x] 2.5 保持 `vectorRank / vectorScore / bm25Rank / bm25Score`、RRF k=60、rerank 与 topK 上限不变；metadata 过滤在候选集上执行，带过滤时词法候选取 50

## 3. 测试

- [x] 3.1 分片写入后可被词法召回；删除文档后不残留词法条目；重建索引后与正文一致
- [x] 3.2 owner 与 kb 隔离：他人分片、跨库分片不返回
- [x] 3.3 3 字及以上中文查询命中预期分片；2 字查询走回退路径仍命中
- [x] 3.4 混合中英、标点与多短语查询：MATCH 表达式正确，过短短语被丢弃
- [x] 3.5 `documentIds` 与 metadata 过滤、topK 截断、RRF 名次与响应字段形状不回归
- [x] 3.6 迁移切分单测覆盖触发器复合语句

## 4. 文档与收尾

- [x] 4.1 `docs/architecture.md` 检索链路更新为 FTS5 trigram + RRF + rerank，并记录子串语义与短查询回退
- [x] 4.2 `docs/coverage.md` 增补词法索引实现位置与验证入口
- [x] 4.3 `docs/changelog.md` 追加本次变更
- [x] 4.4 `docs/backlog.md` 更新迁移扫描项进展（classpath 扫描已落地，BackendTest 拆分保留在 backlog）
- [x] 4.5 运行 `mvn -q test`、`npm run contracts:typecheck && npm run contracts:test`、`npm run frontend:typecheck && npm run frontend:test && npm run frontend:build`
- [x] 4.6 运行 `bash scripts/check.sh`，同步主规格并归档该变更

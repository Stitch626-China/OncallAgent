## 1. 实现

- [x] 1.1 `KnowledgeService.lexical` 将 metadata 键值条件以 `json_each` EXISTS 下推 FTS5 SQL，按 key、JSON 类型与值绑定参数
- [x] 1.2 去掉 metadata 非空时 50 条预取分支，SQL 过滤后固定 `LIMIT 20`；保留 Java `matchesMetadata` 兜底与非标量回退
- [x] 1.3 保持短查询内存 BM25L 回退、`documentIds` 过滤、`bm25Rank`/RRF/响应字段不变

## 2. 测试

- [x] 2.1 构造 60 条高排名但不匹配 metadata 的分片与 1 条目标分片，验证 metadata 过滤后仍召回目标且 `bm25Rank=1`、`rrfScore` 正确
- [x] 2.2 覆盖字符串、整数、布尔 metadata 过滤器同时命中目标分片

## 3. 文档与收尾

- [x] 3.1 更新 `docs/architecture.md` 与 `docs/coverage.md` 记录 metadata 下推与 P32 实现入口
- [x] 3.2 更新 `docs/changelog.md` 与 `docs/backlog.md`（移除已完成项并重编号）
- [x] 3.3 运行 `mvn -q test` 与 `bash scripts/check.sh`，同步主规格并归档该变更

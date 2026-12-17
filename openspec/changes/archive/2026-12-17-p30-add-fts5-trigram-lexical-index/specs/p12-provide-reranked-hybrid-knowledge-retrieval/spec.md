# Spec Delta

## MODIFIED Requirements

### Requirement: P12 混合检索

系统 SHALL 校验query/topK和受限filters；并行执行向量召回与 FTS5 trigram 词法召回（`MATCH` 在 SQLite 内完成 owner/kb/document 过滤，候选上限 20，短语不足 3 字符时回退内存 BM25L），RRF k=60确定性融合最多20候选，真实rerank返回最多5条及全部阶段排名分数。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用混合检索
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

#### Scenario: 词法召回来自持久化索引

- **WHEN** 用户查询命中分片正文中的连续子串
- **THEN** 该分片由词法索引返回并携带 `bm25Rank`、`bm25Score` 参与 RRF 融合，检索过程不加载当前用户全部分片正文

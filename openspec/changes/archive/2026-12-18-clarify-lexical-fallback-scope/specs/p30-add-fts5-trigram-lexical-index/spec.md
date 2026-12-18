# Spec Delta

## MODIFIED Requirements

### Requirement: P30 检索走词法索引

系统 SHALL 对包含至少一个长度不小于 3 字符短语的查询，通过单条 `MATCH` 查询完成词法召回，并在数据库内完成 `owner / kb / document_id` 过滤；此类检索 SHALL NOT 加载当前用户全部 `knowledge_chunks` 正文。查询不含任何长度不小于 3 字符的短语时，系统 SHALL 按 P30 短查询回退要求使用内存 BM25L，该回退路径允许读取当前用户当前知识库的全部分片。返回的 `vectorRank / vectorScore / bm25Rank / bm25Score` 字段与 RRF、rerank、topK 行为 SHALL 保持不变。

#### Scenario: 带过滤的检索

- **WHEN** 用户以 query、topK、documentIds 或 metadata 过滤调用知识检索
- **THEN** 系统返回不超过 topK 的引用，包含两路名次与分数，且不出现他人或未指定文档的分片

#### Scenario: 索引路径不全量加载

- **WHEN** 查询包含至少一个长度不小于 3 字符的短语
- **THEN** 系统按词法候选数量读取分片正文，不读取当前用户当前知识库的全部正文

#### Scenario: 短查询回退例外

- **WHEN** 查询不含任何长度不小于 3 字符的短语
- **THEN** 系统回退内存 BM25L，允许读取当前用户当前知识库全部分片，结果仍带 `bm25Rank` 与 `bm25Score`，不报错且不返回他人分片

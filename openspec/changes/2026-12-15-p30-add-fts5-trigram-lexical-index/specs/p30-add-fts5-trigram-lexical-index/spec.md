# Spec Delta

## Purpose

把知识库词法召回从"每次检索全量扫描内存 BM25L"升级为 SQLite FTS5 trigram 持久化倒排索引，在不改接口契约与融合算法的前提下消除全量加载路径，并为中文提供可预测的子串检索。不覆盖向量召回、RRF 权重、rerank 模型与索引重建的运维命令。

## ADDED Requirements

### Requirement: P30 词法索引持久化

系统 SHALL 以 SQLite FTS5 外部内容表 `knowledge_chunks_fts` 持久化词法倒排索引，正文 SHALL 只保存在 `knowledge_chunks`；索引 SHALL 使用 trigram 分词器，并通过 `AFTER INSERT` 与 `AFTER DELETE` 触发器随分片写入与删除自动同步。

#### Scenario: 索引随分片写入生效

- **WHEN** 文档索引任务成功写入分片
- **THEN** 新分片无需额外重建即可被词法检索命中

#### Scenario: 删除文档清理索引

- **WHEN** 用户删除文档或文档重建索引并替换旧分片
- **THEN** 旧分片的词法条目不再返回，且正文表与词法索引行数一致

#### Scenario: 迁移重建存量

- **WHEN** 应用首次以 V5 迁移启动且已存在历史分片
- **THEN** 迁移在事务内建表、建触发器并重建索引，`schema_migrations` 记录版本 5；重复启动不再次重建

### Requirement: P30 检索走词法索引

系统 SHALL 通过单条 `MATCH` 查询完成词法召回，并在数据库内完成 `owner / kb / document_id` 过滤；检索路径 SHALL NOT 加载当前用户全部 `knowledge_chunks` 正文；返回的 `vectorRank / vectorScore / bm25Rank / bm25Score` 字段与 RRF、rerank、topK 行为 SHALL 保持不变。

#### Scenario: 带过滤的检索

- **WHEN** 用户以 query、topK、documentIds 或 metadata 过滤调用知识检索
- **THEN** 系统返回不超过 topK 的引用，包含两路名次与分数，且不出现他人或未指定文档的分片

#### Scenario: 全量加载被移除

- **WHEN** 任意一次检索执行
- **THEN** 系统按词法候选数量读取分片正文，而非读取当前用户当前知识库的全部正文

### Requirement: P30 中文子串与短查询回退

系统 SHALL 将查询按汉字与字母数字片段切分，仅把长度不小于 3 的片段作为 trigram 短语并以隐式 `AND` 组合；当没有任何片段达到 3 个字符时，系统 SHALL 回退内存 BM25L 计算，保证短查询召回不退化。

#### Scenario: 三字及以上中文查询

- **WHEN** 用户查询"磁盘空间不足"且分片包含该连续子串
- **THEN** 该分片进入词法候选并带 `bm25Rank` 与 `bm25Score`

#### Scenario: 两字查询

- **WHEN** 用户查询"日志"或"磁盘"等不足 3 字符的短语
- **THEN** 系统使用回退路径返回命中分片，不返回空结果且不报错

#### Scenario: 混合短语查询

- **WHEN** 用户查询包含标点、空白或不足 3 字符片段的混合文本
- **THEN** 系统丢弃过短片段、按其余有效短语构造查询，并在全部片段过短时整体回退，不抛出 SQL 或分词异常

### Requirement: P30 隔离与失败边界

系统 SHALL 在词法索引的写入、查询与迁移中保持 owner 隔离；索引不可用或迁移失败时 SHALL 以明确错误终止启动或请求，不得静默退化为无索引全量扫描。

#### Scenario: 跨用户不可见

- **WHEN** 用户 A 查询时库中存在用户 B 的分片
- **THEN** 结果不包含 B 的任何分片与分数

#### Scenario: 迁移失败

- **WHEN** FTS5 不可用或触发器创建失败
- **THEN** 迁移事务回滚、不写入版本 5，应用以启动失败暴露问题

### Requirement: P30 可追溯交付

系统 SHALL 在 `docs/coverage.md` 提供词法索引实现位置与可重复执行的验证入口，并在 `docs/architecture.md` 记录 trigram 子串语义与短查询回退。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅词法索引的实现与验证入口
- **THEN** 文档包含可定位的迁移、服务与测试路径，页面正文引用有效

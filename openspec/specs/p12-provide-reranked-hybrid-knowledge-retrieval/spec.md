# p12-provide-reranked-hybrid-knowledge-retrieval Specification

## Purpose
在Java与AgentScope工作台中提供混合召回、RRF 与真实 Rerank，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P12 混合检索

系统 SHALL 校验query/topK和受限filters；并行执行向量召回与 FTS5 trigram 词法召回（`MATCH` 在 SQLite 内完成 owner/kb/document/metadata 过滤，候选上限 20，短语不足 3 字符时回退内存 BM25L）；过滤后的向量与词法候选 SHALL 按各自保留顺序从 1 连续编号名次并据此计算 RRF 权重；RRF k=60确定性融合最多20候选，真实rerank返回最多5条及全部阶段排名分数。

#### Scenario: 用户使用已实现功能

- **WHEN** 用户按提案的有效输入调用混合检索
- **THEN** 系统返回提案规定的共享协议或界面行为，并保存所需的可恢复状态

#### Scenario: 词法召回来自持久化索引

- **WHEN** 用户查询命中分片正文中的连续子串
- **THEN** 该分片由词法索引返回并携带 `bm25Rank`、`bm25Score` 参与 RRF 融合，检索过程不加载当前用户全部分片正文

#### Scenario: 向量过滤后名次连续

- **WHEN** 向量召回命中中夹杂 metadata 不匹配、documentIds 不匹配或不存在的分片
- **THEN** 保留的向量命中 `vectorRank` 从 1 连续编号，`rrfScore` 按重新编号后的 `1/(60+vectorRank)` 计算，不出现空洞

#### Scenario: 词法 metadata 过滤不截断

- **WHEN** 词法召回带 metadata 过滤且高排名命中均不匹配该条件
- **THEN** SQL 内过滤后再取前 20 条，排名靠后的匹配分片仍被召回，并按过滤后名次参与 RRF

### Requirement: P12 验证与失败边界

系统 SHALL 在混合检索的输入校验、用户归属和外部失败边界返回明确结果，不伪造成功、日志、向量或来源；自动测试使用临时配置和外部边界桩，真实服务验收单独记录。

#### Scenario: 校验或依赖失败

- **WHEN** 输入无效、访问其他用户资源或对应必需依赖不可用
- **THEN** 系统通过统一错误或明确检查结果报告问题，保持用户隔离及正确持久状态

### Requirement: P12 可追溯交付

系统 SHALL 在docs/coverage.md提供本功能实现位置与可重复执行的验证入口。

#### Scenario: 查阅功能记录

- **WHEN** 开发者查阅本功能的实现与验证入口
- **THEN** 文档包含可定位的实现路径和验证命令，页面的正文引用有效

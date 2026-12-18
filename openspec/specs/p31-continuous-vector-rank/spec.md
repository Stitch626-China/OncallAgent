# p31-continuous-vector-rank Specification

## Purpose
在Java与AgentScope工作台中提供混合检索过滤后连续名次与 RRF 权重的规格约束，采用统一HTTP/SSE协议。
## Requirements
### Requirement: P31 向量过滤后名次连续

系统 SHALL 在向量召回命中经过分片存在性、`documentIds` 与 metadata 过滤后，对保留候选按向量结果顺序重新编号 `vectorRank` 1..N，并按重新编号后的名次计算向量 RRF 权重；`vectorScore`、词法名次累加、融合候选上限、rerank 与响应字段 SHALL 保持不变。

#### Scenario: 过滤后保留候选连续编号

- **WHEN** 向量结果中前序命中因 metadata 不匹配、documentIds 不匹配或分片不存在被跳过
- **THEN** 保留命中的 `vectorRank` 从 1 开始连续编号，不出现空洞

#### Scenario: RRF 权重按新名次计算

- **WHEN** 向量候选过滤后以名次 N 进入融合
- **THEN** 其向量部分 `rrfScore` 为 `1/(60+N)`，再与词法权重累加

#### Scenario: 无过滤场景不变

- **WHEN** 向量命中全部通过过滤
- **THEN** `vectorRank`、`vectorScore` 与原有响应字段及排序保持一致

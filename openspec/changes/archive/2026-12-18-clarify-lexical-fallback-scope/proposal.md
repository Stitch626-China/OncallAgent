## Why

P30 主规格把"不全量加载分片正文"写成了无条件承诺：需求正文为"检索路径 SHALL NOT 加载当前用户全部 `knowledge_chunks` 正文"，场景为"任意一次检索执行"。但同规格又要求短查询回退内存 BM25L，而回退必须读取当前用户当前知识库的全部分片。两条要求互相矛盾，实现（与 design 决策 6 一致）只在索引路径不全量加载，规格需要收回过度承诺，避免后续验收按字面判定实现违规。

## What Changes

- 修改 `P30 检索走词法索引`：把"不全量加载"限定为"包含至少一个长度不小于 3 字符短语的查询"，并显式声明不含有效短语的查询按短查询回退处理。
- 修改场景"全量加载被移除"为"索引路径不全量加载"，触发条件从"任意一次检索"收敛为"查询包含至少一个 ≥3 字符短语"。
- 新增场景"短查询回退例外"：无有效短语时允许读取当前用户当前知识库全部分片，结果仍带 `bm25Rank` 与 `bm25Score`。
- `docs/architecture.md` 补充一句话，明确索引路径与回退路径的读取差异。
- 不修改任何代码、数据库、接口契约与前端。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `p30-add-fts5-trigram-lexical-index`: 收敛"不全量加载"的适用范围，补短查询回退例外场景。

## Impact

- 规格：`openspec/specs/p30-add-fts5-trigram-lexical-index/spec.md` 中一条需求与两条场景。
- 文档：`docs/architecture.md` 检索段一句话、`docs/changelog.md` 追加一条；`docs/changes/` 与侧栏由 `npm run wiki:sync` 生成。
- 代码、数据库、接口契约、前端：无变化。

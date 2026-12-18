## 1. 规格

- [x] 1.1 新建 delta 规格：MODIFIED `P30 检索走词法索引`，按"是否包含 ≥3 字符短语"限定不全量加载，补"短查询回退例外"场景
- [x] 1.2 运行 `OPENSPEC_TELEMETRY=0 npx openspec validate 2026-12-18-clarify-lexical-fallback-scope --strict`

## 2. 文档

- [x] 2.1 `docs/architecture.md` 检索段明确"索引路径不全量加载、短查询回退读取当前库全部分片"
- [x] 2.2 `docs/changelog.md` 追加 2026-12-18 一条，说明规格措辞收敛且无代码变化

## 3. 归档与生成

- [x] 3.1 `openspec archive 2026-12-18-clarify-lexical-fallback-scope` 合并主规格
- [x] 3.2 `npm run wiki:sync` 生成设计记录页与侧栏（禁止手改生成物）
- [x] 3.3 `OPENSPEC_TELEMETRY=0 npx openspec validate --all` 与 `npm run docs:build` 通过

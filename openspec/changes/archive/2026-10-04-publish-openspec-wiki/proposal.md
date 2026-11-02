## Why

功能设计文档与导航是Agent Java工作台的功能模块，提供功能设计文档。

## What Changes

VitePress提供功能设计记录、可导航目录和侧栏；正文通过相对符号链接与include引用设计文件，文档审计检查引用目标和规格正文一致性。

## Capabilities

### New Capabilities

- `p27-publish-openspec-wiki`：功能设计文档与导航。

### Modified Capabilities

无。

## Impact

VitePress提供功能设计记录、可导航目录和侧栏；正文通过相对符号链接与include引用设计文件，文档审计检查引用目标和规格正文一致性。

实现：`scripts/sync-wiki.mjs`、`docs/.vitepress/config.mts`、`.codex/skills/publish-openspec-wiki/SKILL.md`。检查：文档正文引用与构建。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

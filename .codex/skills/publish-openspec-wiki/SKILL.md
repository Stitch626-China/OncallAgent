---
name: publish-openspec-wiki
description: 同步此Java工作台的OpenSpec活动及归档变更到VitePress WIKI，在创建或归档change后使用。
---
从仓库根目录运行 `node scripts/sync-wiki.mjs active|archive|all`。
页面只能通过 include 引用 OpenSpec 原 artifacts，不复制正文。`docs/openspec` 必须为相对符号链接，Windows需要Developer Mode与Git symlink支持。
归档前确认 delta spec 已同步到 main specs；archive同步会检查 requirement 标题存在于主规格。
运行 `node scripts/sync-wiki.mjs audit` 核验全部 include目标，再运行 `npm run docs:build`。构建成功不能替代include审计。

#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -q test
npm run contracts:typecheck
npm --workspace packages/api-contracts test
npm run frontend:typecheck
npm run frontend:test
npm run frontend:build
OPENSPEC_TELEMETRY=0 npx openspec validate --all
# 生成物漂移检查：重新导出 OpenAPI 与 wiki 后，生成文件不得发生变化
# 用 Node 计算 SHA-256，兼容 macOS 与 Linux（避免依赖 sort -z / sha256sum）
snapshot() { node -e 'const fs=require("fs"),p=require("path"),c=require("crypto");const walk=d=>fs.statSync(d).isDirectory()?fs.readdirSync(d).sort().flatMap(n=>walk(p.join(d,n))):[d];for(const f of [...walk("docs/changes"),"docs/.vitepress/wiki-sidebar.json","src/main/resources/openapi.json"].sort())console.log(c.createHash("sha256").update(fs.readFileSync(f)).digest("hex"),f)'; }
before=$(snapshot)
npm run openapi:export
node scripts/sync-wiki.mjs all
[ "$before" = "$(snapshot)" ] || { echo "生成物与契约/openspec 不一致，请重新生成并提交"; exit 1; }
npm run docs:build
# 构建断言：每个设计记录页面都必须真正渲染出 proposal 正文，防止 include 静默为空
for page in docs/.vitepress/dist/changes/*/*/index.html; do
  grep -q 'id="why"' "$page" || { echo "wiki正文缺失: $page"; exit 1; }
done
docker compose -f infra/compose.yaml config --quiet
bash -n scripts/start-local.sh scripts/fixtures.sh
git diff --check

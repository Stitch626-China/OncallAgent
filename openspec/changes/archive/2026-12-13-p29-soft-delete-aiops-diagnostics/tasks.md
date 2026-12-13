## 1. 契约与接口

- [x] 1.1 在 `packages/api-contracts/src/protected-data.ts` 新增 `AiopsDiagnosticDeleteResponse`（`taskId`、`deletedAt`）
- [x] 1.2 在 `packages/api-contracts/src/openapi.ts` 增加 `DELETE /aiops/diagnostics/{diagnosticId}` 与删除响应 schema
- [x] 1.3 运行 `npm run openapi:export` 同步 `src/main/resources/openapi.json`

## 2. 后端查询与可见性

- [x] 2.1 调整 `Store.page`，支持 `deletedAt IS NULL` 与 `archivedAt IS NULL` 组合过滤
- [x] 2.2 `DiagnosisService.list` 始终排除 `deletedAt` 非空诊断，`includeArchived` 仅影响归档过滤
- [x] 2.3 `DiagnosisService.cases` 始终排除 `deletedAt` 非空案例
- [x] 2.4 `DiagnosisService.get` / `chain` / SSE 对已删除诊断返回 `BUSINESS_NOT_FOUND`
- [x] 2.5 `archive` / `unarchive` 对已删除诊断返回 `BUSINESS_NOT_FOUND`

## 3. 后端删除实现

- [x] 3.1 实现 `DiagnosisService.delete(owner, task)`：终态校验、跨用户拒绝、重复删除幂等
- [x] 3.2 在事务内写入诊断与全部子案例的 `deletedAt`，不触碰证据链、任务与事件
- [x] 3.3 `persistCase` 继承诊断 `deletedAt`，并与 `delete` / `archive` 串行化，覆盖延迟完成案例
- [x] 3.4 在 `ApiController` 增加 `DELETE /aiops/diagnostics/{id}` 路由与响应

## 4. 前端交互

- [x] 4.1 `aiopsClient.ts` 增加 `deleteDiagnostic`
- [x] 4.2 `stores/aiops.ts` 增加删除动作：移除历史、清空当前选中与证据链、刷新案例库、错误回滚
- [x] 4.3 `AiopsHistory.vue` 增加删除按钮与 `delete` 事件，阻止冒泡避免误触选中
- [x] 4.4 `AiopsView.vue` 增加详情页删除按钮与二次确认，说明“仅移除入口，证据链永久保留”
- [x] 4.5 补充删除按钮的 `title` / `aria-label` 与现有设计令牌样式

## 5. 测试

- [x] 5.1 后端：终态删除成功，历史与归档视图均隐藏，详情与证据链返回 404
- [x] 5.2 后端：运行中删除返回 409、跨用户返回 403、重复删除幂等
- [x] 5.3 后端：删除联动案例 `deletedAt`，删除后延迟完成的案例仍隐藏，案例知识检索不受影响
- [x] 5.4 契约与 OpenAPI：删除类型、路由与导出快照
- [x] 5.5 前端：store 删除后状态收尾、历史列表删除事件、详情确认与取消

## 6. 文档与收尾

- [x] 6.1 更新 `docs/coverage.md` 的诊断删除入口与验证位置
- [x] 6.2 在 `docs/changelog.md` 记录软删除语义与影响面
- [x] 6.3 更新 `docs/backlog.md`：删除语义已定，移除待定项
- [x] 6.4 运行 `mvn -q test`、`npm run contracts:typecheck && npm run contracts:test`、`npm run frontend:typecheck && npm run frontend:test && npm run frontend:build`
- [x] 6.5 运行 `bash scripts/check.sh`，随后同步主规格并归档该变更

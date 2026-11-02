## Why

用户认证是Agent Java工作台的功能模块，提供用户认证。

## What Changes

注册使用Argon2id密码哈希；随机Bearer token仅保存摘要；登录、me、logout可恢复或吊销持久会话。

## Capabilities

### New Capabilities

- `p04-add-user-authentication`：用户认证。

### Modified Capabilities

无。

## Impact

注册使用Argon2id密码哈希；随机Bearer token仅保存摘要；登录、me、logout可恢复或吊销持久会话。

实现：`auth/AuthService.java`、`apps/frontend/src/stores/auth.ts`。验证：Argon2、失效和注销。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

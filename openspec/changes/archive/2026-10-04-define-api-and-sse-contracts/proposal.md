## Why

统一 HTTP、错误、OpenAPI 与 SSE 契约是Agent Java工作台的功能模块，提供HTTP及SSE协议。

## What Changes

返回共享HTTP envelope和X-Request-ID；提供共享OpenAPI；SSE仅使用content.delta、reasoning.delta、tool.call、reference.source、task.status、report、complete、error目录。

## Capabilities

### New Capabilities

- `p02-define-api-and-sse-contracts`：统一 HTTP、错误、OpenAPI 与 SSE 契约。

### Modified Capabilities

无。

## Impact

返回共享HTTP envelope和X-Request-ID；提供共享OpenAPI；SSE仅使用content.delta、reasoning.delta、tool.call、reference.source、task.status、report、complete、error目录。

实现：`api/Protocol.java`、`api/ApiController.java`、`packages/api-contracts/src`。验证：envelope、鉴权、SSE与24项contract测试。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

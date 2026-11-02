## Why

锁定技术栈与安全 Monorepo 骨架是Agent Java工作台的功能模块，提供工程与配置。

## What Changes

采用Java17、Spring Boot MVC、AgentScope2.0.3和Maven标准源码布局；仅深合并config/project.json与config/user.project.json，前端仅暴露允许的公开字段。

## Capabilities

### New Capabilities

- `p01-bootstrap-project-foundation`：锁定技术栈与安全 Monorepo 骨架。

### Modified Capabilities

无。

## Impact

采用Java17、Spring Boot MVC、AgentScope2.0.3和Maven标准源码布局；仅深合并config/project.json与config/user.project.json，前端仅暴露允许的公开字段。

实现：`config/ProjectConfig.java`、`pom.xml`、`scripts/launch-local.mjs`。验证：配置合并、独立端口、构建。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

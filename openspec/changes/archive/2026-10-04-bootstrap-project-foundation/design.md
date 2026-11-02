## Context

工作台由Java后端、Vue前端、共享接口契约和本地配置组成。

## Goals / Non-Goals

使用标准Maven源码布局，前后端通过统一HTTP/SSE协议交互。

## Decisions

SpringBoot承载HTTP/SSE；AgentScope负责模型工具推理；SQLite JDBC存储业务资源，Milvus提供隔离向量召回。

## Risks / Trade-offs

外部依赖验收单独记录。模型配置只从JSON读取。

## 运行配置

独立8081、var数据库与agent_java_knowledge集合。

## 功能实现定位

采用Java17、Spring Boot MVC、AgentScope2.0.3和Maven标准源码布局；仅深合并config/project.json与config/user.project.json，前端仅暴露允许的公开字段。

实现：`config/ProjectConfig.java`、`pom.xml`、`scripts/launch-local.mjs`。验证：配置合并、独立端口、构建。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

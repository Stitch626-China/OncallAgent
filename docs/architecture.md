# 系统架构

```mermaid
flowchart LR
  Vue[Vue 3 工作台] --> HTTP[Spring MVC HTTP / SSE]
  HTTP --> Auth[用户认证与作用域]
  HTTP --> SQL[(SQLite JDBC)]
  HTTP --> Chat[AgentScope ReActAgent]
  Chat --> Tools[知识 / MCP / 时间 / Skill]
  Tools --> Retrieval[Milvus + FTS5 trigram + RRF + rerank]
  Retrieval --> Milvus[(Milvus)]
  Chat --> Qwen[Qwen OpenAI-compatible]
  HTTP --> Jobs[持久任务 lease / heartbeat]
  Jobs --> Diagnosis[AgentScope Plan / Execute / Replan / Report]
  Diagnosis --> CLS[官方 CLS MCP]
  Diagnosis --> Cases[自动案例知识索引]
  Cases --> Retrieval
```

## 编排与持久化

后端采用标准Maven目录。领域服务与外部Provider分开，Spring负责装配。ReActAgent承载工具循环，QwenProvider以显式OpenAIChatModel builder读取JSON配置。Embedding和rerank采用独立HTTP边界。

聊天SQLite原始消息是历史事实源，每轮取当前用户与会话的消息，按压缩边界构建AgentScope输入；Prompt和Skill目录注入说明，正文按需加载。每轮引用列表独立；ToolBase包装器保存开始、成功/失败及耗时审计。

诊断使用AgentScope模型在规划、再规划、报告阶段推理，Java领域状态机执行真实MCP工具。每个phase保存SQLite检查点，重试/重启恢复plan、next、replans、executed。用户中断不会因SSE关闭而删除任务。只读诊断拒绝上传、删除、修改等工具。

任务使用独立后台线程池与SQLite队列，领取时CAS更新，运行心跳延长租约。重启回收过期租约；失败有界重试，取消中断执行，事件持久化并支持Last-Event-ID重放。SSE 建连发送 connected 注释帧，空闲每 15 秒发送 ping 注释帧；诊断事件流每 500ms 轮询一次任务事件。

成功诊断生成报告和report-evidence关联，随后独立持久case任务生成结构化案例并调度索引。案例id与task绑定，生成与重试保持幂等；失败诊断不生成案例。引用和反馈均按user过滤。

## 存储与检索

版本化SQL迁移位于src/main/resources/db/migration，启动时扫描按版本号升序执行。用户、认证会话、资源、后台任务、事件、知识与词法索引分别存储，资源键带kind/id并强制owner。所有HTTP身份来自Bearer认证。

向量实体带ownerUserId、tenantId、knowledgeBaseId和documentId。检索与删除同时过滤owner/tenant；Embedding输入为原始字符串且每批<=10条、维度1024。词法索引使用 SQLite FTS5 外部内容表 `knowledge_chunks_fts`（`V5.sql`，trigram 分词，`AFTER INSERT`/`AFTER DELETE` 触发器同步分片写入与删除），词法召回走单条 `MATCH` 查询并在数据库内过滤 `owner/kb/document_id` 与 metadata（`json_each` 按键、JSON 类型与值精确匹配，过滤后再取前 20），索引路径不再全量加载分片正文。查询按汉字与字母数字片段切分，长度不小于 3 的短语以隐式 AND 做子串匹配；不足 3 字符的短查询回退内存 BM25L，回退路径会读取当前用户当前知识库的全部分片，以保持原有召回。向量与词法两路并行召回后，过滤后的保留候选按各自顺序从 1 连续编号名次，RRF k=60按名次合并前20个候选，真实Qwen rerank返回最多5条，保留排名和分数。

PDFBox提取PDF正文，DocumentSplitter提供固定长度、段落和Markdown标题切分。HTTP envelope、错误码与SSE事件由共享TypeScript契约描述；OpenAPI作为Java资源提供。

## 运行边界

Compose只承载etcd、MinIO、Milvus、Attu与Alertmanager。Spring、Vue和官方CLS MCP运行在主机。Java服务使用独立业务数据库与集合，复用既有基础设施。日志只记录关联ID、状态和耗时，不记录用户正文、query、token或完整工具参数。

## Why

Qwen/OpenAI-compatible 模型提供者是Agent Java工作台的功能模块，提供Qwen模型边界。

## What Changes

使用AgentScope OpenAIChatModel对接真实Qwen；Embedding固定1024维、每批最多10条且保序；调用真实rerank并显式处理依赖错误。

## Capabilities

### New Capabilities

- `p06-configure-qwen-model-providers`：Qwen/OpenAI-compatible 模型提供者。

### Modified Capabilities

无。

## Impact

使用AgentScope OpenAIChatModel对接真实Qwen；Embedding固定1024维、每批最多10条且保序；调用真实rerank并显式处理依赖错误。

实现：`model/QwenProvider.java`。验证：真实问答、23条Embedding分批测试。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

## Why

Durable AIOps 诊断、证据链与报告是Agent Java工作台的功能模块，提供可恢复诊断与证据。

## What Changes

先检索owner SOP，再发现启用的SearchLog MCP，AgentScope模型规划、真实查询、最多8次执行和2次重规划；逐行保存steps/audits/evidence/checkpoints/report links并重放持久SSE；模型报告失败提供基于真实证据且根因未知的中文fallback。

## Capabilities

### New Capabilities

- `p21-run-aiops-diagnosis-and-store-evidence`：Durable AIOps 诊断、证据链与报告。

### Modified Capabilities

无。

## Impact

先检索owner SOP，再发现启用的SearchLog MCP，AgentScope模型规划、真实查询、最多8次执行和2次重规划；逐行保存steps/audits/evidence/checkpoints/report links并重放持久SSE；模型报告失败提供基于真实证据且根因未知的中文fallback。

实现：`aiops/DiagnosisService.java`、`jobs/JobRuntime.java`。验证：真实CLS日志、planner/replanner/checkpoints。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

## Why

诊断案例自动沉淀与知识闭环是Agent Java工作台的功能模块，提供案例知识闭环。

## What Changes

成功且有报告才由独立持久case任务幂等保存结构化案例和diagnostic-case Markdown并正常索引；保留诊断/report/evidence metadata；legacy手动路径只创建文档及任务，重复冲突，不创建结构化case。

## Capabilities

### New Capabilities

- `p22-persist-and-automate-diagnosis-cases`：诊断案例自动沉淀与知识闭环。

### Modified Capabilities

无。

## Impact

成功且有报告才由独立持久case任务幂等保存结构化案例和diagnostic-case Markdown并正常索引；保留诊断/report/evidence metadata；legacy手动路径只创建文档及任务，重复冲突，不创建结构化case。

实现：`aiops/DiagnosisService.java`、`knowledge/KnowledgeService.java`。验证：自动案例索引再检索、legacy独立测试。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

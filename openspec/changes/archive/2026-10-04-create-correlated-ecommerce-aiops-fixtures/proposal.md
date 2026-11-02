## Why

十套相关联的 Java 电商 AIOps Fixtures是Agent Java工作台的功能模块，提供十套Java电商夹具。

## What Changes

十套事故共享incident_id/trace_id/service/sop_id关联症状、指标、异常、根因候选与恢复步骤；generate/upload/alerts/seed显式分离，普通启动无夹具副作用。

## Capabilities

### New Capabilities

- `p25-create-correlated-ecommerce-aiops-fixtures`：十套相关联的 Java 电商 AIOps Fixtures。

### Modified Capabilities

无。

## Impact

十套事故共享incident_id/trace_id/service/sop_id关联症状、指标、异常、根因候选与恢复步骤；generate/upload/alerts/seed显式分离，普通启动无夹具副作用。

实现：`fixtures/FixtureCli.java`、`src/main/resources/fixtures/incidents.json`。验证：实际上传30日志、10告警、seed10SOP。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

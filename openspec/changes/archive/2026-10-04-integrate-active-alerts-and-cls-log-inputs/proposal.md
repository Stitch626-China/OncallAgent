## Why

真实告警入口与 CLS 日志输入是Agent Java工作台的功能模块，提供告警与CLS输入。

## What Changes

从Prometheus v1和Alertmanager v2读取真实active告警并保存原始labels/annotations/context；官方Java CLS SDK仅在显式fixture命令上传合成开发日志。

## Capabilities

### New Capabilities

- `p20-integrate-active-alerts-and-cls-log-inputs`：真实告警入口与 CLS 日志输入。

### Modified Capabilities

无。

## Impact

从Prometheus v1和Alertmanager v2读取真实active告警并保存原始labels/annotations/context；官方Java CLS SDK仅在显式fixture命令上传合成开发日志。

实现：`aiops/AlertService.java`、`fixtures/FixtureCli.java`。验证：实际Alertmanager与官方CLS SDK。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

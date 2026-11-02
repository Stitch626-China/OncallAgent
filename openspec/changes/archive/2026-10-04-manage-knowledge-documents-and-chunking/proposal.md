## Why

知识文档与切分策略是Agent Java工作台的功能模块，提供文档及切分。

## What Changes

只接受有效UTF8 Markdown及PDF，最大10MiB；每个用户一个稳定隐式知识库；paragraph、markdown-heading、fixed-character预览与索引共用实现，仅fixed允许长度和overlap。

## Capabilities

### New Capabilities

- `p10-manage-knowledge-documents-and-chunking`：知识文档与切分策略。

### Modified Capabilities

无。

## Impact

只接受有效UTF8 Markdown及PDF，最大10MiB；每个用户一个稳定隐式知识库；paragraph、markdown-heading、fixed-character预览与索引共用实现，仅fixed允许长度和overlap。

实现：`knowledge/KnowledgeService.java`、`knowledge/DocumentSplitter.java`。验证：MD/PDF政策、重复覆盖、Unicode切分。HTTP/SSE使用共享契约，数据库资源按kind/id逐行存储，领域steps/evidence/reports/checkpoints具有单独可查询记录。

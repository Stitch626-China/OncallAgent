# OpenSpec 使用说明（中文标注）

本项目的节奏是两层：小改动直接实现并在[升级与优化记录](./changelog)追加一条；结构性功能按 OpenSpec（规格驱动开发）走“提案 → 设计 → 任务 → 增量规格 → 归档并同步主规格”。设计正文的唯一事实源是仓库根目录 `openspec/`，文档站的[功能设计记录](./changes/)由脚本生成，不要手改。

## 术语对照

| 英文标识 | 中文含义 | 本项目位置 |
|---|---|---|
| OpenSpec | 规格驱动开发工具 | `openspec/` |
| capability | 能力（长期规格单元） | `openspec/specs/pNN-<英文名>/spec.md` |
| spec | 主规格（能力的当前事实） | 同上 |
| change | 变更（一次功能提案） | `openspec/changes/<英文变更名>/` |
| proposal | 变更提案（为什么、改什么） | `proposal.md` |
| design | 技术设计（怎么做、取舍） | `design.md` |
| tasks | 实现任务清单（可勾选） | `tasks.md` |
| delta spec | 增量规格（只写本次新增/修改/删除的需求） | `specs/<capability>/spec.md` |
| Requirement | 需求（`### Requirement: P28 中文标题`） | 增量规格与主规格 |
| Scenario | 场景（需求下的可验证分支） | `#### Scenario: 中文说明` |
| archive | 归档（合并主规格后移入归档） | `openspec/changes/archive/YYYY-MM-DD-<英文变更名>/` |
| validate | 校验（结构、需求与场景完整性） | `openspec validate` |

## 命名约定

- 目录与文件名用英文 kebab-case；正文、需求标题、场景说明用中文。
- 主规格固定 `pNN-<英文能力名>`，`NN` 与需求编号一致：`p28-archive-aiops-diagnostics` 对应 `### Requirement: P28 诊断与案例可逆归档`。
- 进行中的变更目录用英文名（可带 `pNN-` 前缀），且**必须以字母开头**，例如 `p31-continuous-vector-rank`；不要给变更目录加日期前缀，否则 OpenSpec CLI 的 `status --change`、`archive` 等命令会报 `Invalid change name`。
- 归档由 `npx openspec archive <变更名>` 自动添加归档日期前缀并移入 `openspec/changes/archive/`，例如 `p31-continuous-vector-rank` → `2026-12-18-p31-continuous-vector-rank`；归档后运行 `npm run wiki:sync` 刷新设计记录页与侧栏。
- `.openspec.yaml` 固定写 `schema: spec-driven` 与 `created: YYYY-MM-DD`；可选 `title` 覆盖设计记录页面标题（多能力变更避免以首个需求名概括全部主题）。
- `scripts/sync-wiki.mjs` 会校验上述命名：活跃变更名须字母开头，归档目录须为单日期前缀 + 英文名，避免日期前缀错误与重复日期归档。

## 日常流程

命令后的括号是中文说明；结构性变更的 `proposal.md`、`design.md`、`tasks.md`、delta spec 正文一律中文。

```bash
npx openspec list                      # 查看进行中的变更
npx openspec list --specs              # 查看全部能力（主规格）
npx openspec show <变更名>              # 查看某个变更的提案与增量
npx openspec status --change <变更名>   # 查看 proposal/design/tasks 完成度
npx openspec instructions <产物>        # 获取 proposal/design/tasks/specs 的写作指引
OPENSPEC_TELEMETRY=0 npx openspec validate --all   # 校验全部变更与规格
npx openspec archive <变更名>           # 归档：合并增量到主规格并移入 archive
npm run wiki:sync                      # 生成 docs/changes 与侧栏（禁止手改生成物）
npm run wiki:audit                     # 仅审计生成页面 include 目标存在且未越界
npm run docs:build                     # 构建文档站
bash scripts/check.sh                  # 完整检查（含生成物漂移与正文断言）
```

新建变更时，可以让 AI 按 `openspec-propose` 技能生成，也可以手工建目录后补齐 `proposal.md`、`design.md`、`tasks.md`、`specs/<capability>/spec.md` 与 `.openspec.yaml`。纯文档或工具类变更可用 `openspec archive <变更名> --skip-specs` 跳过主规格合并。归档完成后运行 `npm run wiki:sync` 重新生成设计记录页与侧栏，并执行 `bash scripts/check.sh` 校验生成物无漂移。

## 写作要求

- `proposal.md` 写清 Why（为什么做）、What Changes（改什么）、Impact（影响面），中文。
- delta spec 只写本次变化；每条 Requirement 至少一个 Scenario，写明触发条件与可观察结果。
- `tasks.md` 用 `- [ ]`，完成后改 `- [x]`；归档前应全部勾选。
- 归档前确认主规格已同步；`npm run wiki:sync` 会校验每个归档 delta 的需求标题存在于主规格，且对同一需求仅将最新归档的正文与主规格逐字比对（换行已统一，后续变更修改过的历史归档正文不会误报）。
- 不手改 `docs/changes`、`docs/.vitepress/wiki-sidebar.json` 与 `src/main/resources/openapi.json`，它们由脚本生成。

## 常见问题

- 设计页面只有“功能概述 / 设计 / 实现检查”标题：先跑 `npm run wiki:sync` 再 `npm run docs:build`；`scripts/check.sh` 会断言每个页面都含 `id="why"`。
- Windows 不需要 `docs/openspec` 符号链接：生成器直接读取仓库根 `openspec`。
- 校验提示 `Purpose section is too brief`：给对应能力补 2-3 句 Purpose，说明目的、边界与不覆盖范围。

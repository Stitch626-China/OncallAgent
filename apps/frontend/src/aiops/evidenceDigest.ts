import type { AiopsDiagnosticEvidence, ToolCallAudit } from "@agent-java/api-contracts";

export type EvidenceTone = "supports" | "empty" | "failed" | "neutral";

export interface EvidenceDigest {
  readonly headline: string;
  readonly details: readonly string[];
  readonly tone: EvidenceTone;
}

export const evidenceToneLabel: Record<EvidenceTone, string> = {
  supports: "支持",
  empty: "无数据",
  failed: "失败",
  neutral: "参考"
};

const AGGREGATE_KEYS = ["total", "count", "err_cnt", "error_count", "slow_cnt", "slow_count"] as const;

const TOOL_INTENTS: Record<string, string> = {
  SearchLog: "查询告警窗口日志",
  DescribeIndex: "核对日志索引配置",
  TextToSearchLogQuery: "生成日志查询语句",
  knowledge_retrieval: "检索 SOP 与历史案例"
};

export function toolIntent(tool: string, purpose?: string): string {
  return purpose?.trim() || TOOL_INTENTS[tool] || `执行 ${tool}`;
}

function record(value: unknown): Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {};
}

function parseJson(value: string): unknown {
  try {
    return JSON.parse(value) as unknown;
  } catch {
    return null;
  }
}

function unwrap(value: unknown): unknown {
  let current = value;
  for (let depth = 0; depth < 4; depth += 1) {
    if (typeof current === "string") {
      const next = parseJson(current);
      if (next === null || typeof next === "string") break;
      current = next;
      continue;
    }
    const content = record(current).content;
    if (!Array.isArray(content) || content.length !== 1) break;
    const text = record(content[0]).text;
    if (typeof text !== "string") break;
    const next = parseJson(text);
    if (next === null) break;
    current = next;
  }
  return current;
}

function scalar(value: unknown): value is string | number | boolean {
  return typeof value === "string" || typeof value === "number" || typeof value === "boolean";
}

function logLine(value: unknown): string {
  let row = record(value);
  if (typeof row.LogJson === "string") row = record(parseJson(row.LogJson));
  const preferred = ["timestamp", "level", "service", "message", "latency_ms"]
    .map((key) => row[key])
    .filter(scalar)
    .map(String);
  if (preferred.length > 0) return preferred.slice(0, 4).join(" · ");
  return Object.entries(row)
    .filter(([, item]) => scalar(item))
    .slice(0, 6)
    .map(([key, item]) => `${key}：${String(item)}`)
    .join(" · ");
}

function isAggregate(row: Record<string, unknown>): boolean {
  return AGGREGATE_KEYS.some((key) => key in row);
}

function aggregateDigest(row: Record<string, unknown>): EvidenceDigest {
  const entries = AGGREGATE_KEYS.filter((key) => typeof row[key] === "number").map(
    (key) => `${key}：${String(row[key])}`
  );
  const zero = AGGREGATE_KEYS.every((key) => typeof row[key] !== "number" || row[key] === 0);
  return {
    headline: zero ? "聚合结果为 0：窗口内无匹配数据" : "聚合结果",
    details: entries,
    tone: zero ? "empty" : "supports"
  };
}

function searchLogDigest(value: unknown): EvidenceDigest {
  if (Array.isArray(value)) {
    const rows = value.map((item) => (typeof item === "string" ? (parseJson(item) ?? item) : item));
    if (rows.length === 0) return { headline: "窗口内无匹配日志", details: [], tone: "empty" };
    const first = record(rows[0]);
    if (isAggregate(first)) return aggregateDigest(first);
    return {
      headline: `命中 ${rows.length} 条日志`,
      details: rows.slice(0, 2).map(logLine).filter(Boolean),
      tone: "supports"
    };
  }
  const row = record(value);
  const records = Array.isArray(row.records) ? row.records : [];
  if (records.length > 0) {
    const first = record(records[0]);
    if (isAggregate(first)) return aggregateDigest(first);
    const count = typeof row.recordCount === "number" ? row.recordCount : records.length;
    return {
      headline: `命中 ${count} 条日志`,
      details: records.slice(0, 2).map(logLine).filter(Boolean),
      tone: "supports"
    };
  }
  if (isAggregate(row)) return aggregateDigest(row);
  if (typeof row.recordCount === "number")
    return row.recordCount === 0
      ? { headline: "窗口内无匹配日志", details: [], tone: "empty" }
      : { headline: `命中 ${row.recordCount} 条日志`, details: [], tone: "supports" };
  return genericDigest(value);
}

function indexDigest(value: unknown): EvidenceDigest {
  const row = record(value);
  const nested = Object.values(row).find(
    (item) => typeof item === "object" && item !== null && !Array.isArray(item)
  );
  const info = "status" in row || "Status" in row || "fields" in row ? row : record(nested);
  const status = info.status ?? info.Status;
  const rawFields = info.fields;
  const fields = Array.isArray(rawFields)
    ? rawFields
        .map((item) =>
          typeof item === "string" ? item : String(record(item).fieldName ?? record(item).name ?? "")
        )
        .filter(Boolean)
    : Object.keys(record(rawFields));
  if (status === undefined && fields.length === 0) return genericDigest(value);
  const enabled = status === true || status === "true" || status === 1;
  return {
    headline: enabled ? "索引已开启" : "索引未开启或状态未知",
    details: fields.length ? [`已建字段索引：${fields.slice(0, 6).join("、")}`] : [],
    tone: enabled ? "supports" : "empty"
  };
}

function genericDigest(value: unknown): EvidenceDigest {
  if (value === null || value === undefined)
    return { headline: "工具未返回数据", details: [], tone: "empty" };
  if (Array.isArray(value))
    return {
      headline: `返回 ${value.length} 项结果`,
      details: value.slice(0, 2).map(logLine).filter(Boolean),
      tone: value.length > 0 ? "neutral" : "empty"
    };
  if (typeof value === "string")
    return {
      headline: value.length > 120 ? `${value.slice(0, 117)}...` : value,
      details: [],
      tone: "neutral"
    };
  const row = record(value);
  const details = Object.entries(row)
    .filter(([, item]) => scalar(item))
    .slice(0, 4)
    .map(([key, item]) => `${key}：${String(item)}`);
  return details.length > 0
    ? { headline: "返回关键字段", details, tone: "neutral" }
    : {
        headline: `已返回结构化结果（${Object.keys(row).length} 个字段）`,
        details: [],
        tone: "neutral"
      };
}

function digestByTool(tool: string, value: unknown): EvidenceDigest {
  if (tool === "SearchLog") return searchLogDigest(value);
  if (tool === "DescribeIndex") return indexDigest(value);
  if (tool === "TextToSearchLogQuery")
    return { headline: "已生成只读查询语句，未返回日志数据", details: [], tone: "neutral" };
  return genericDigest(value);
}

export function digestEvidence(evidence: AiopsDiagnosticEvidence): EvidenceDigest {
  if (evidence.kind === "knowledge_reference") {
    const ref = record(evidence.payload);
    const source = String(ref.source ?? ref.title ?? evidence.source ?? "知识库");
    const excerpt = String(ref.excerpt ?? evidence.summary ?? "").trim();
    return {
      headline: `知识引用：${source}`,
      details: excerpt ? [excerpt.length > 100 ? `${excerpt.slice(0, 97)}...` : excerpt] : [],
      tone: "neutral"
    };
  }
  const digest = digestByTool(evidence.source, unwrap(evidence.payload.result ?? evidence.payload));
  if (digest.tone !== "neutral" || digest.headline !== "返回关键字段") return digest;
  const summary = evidence.summary.trim();
  if (summary && !/^[\[{]/.test(summary))
    return {
      headline: summary.length > 80 ? `${summary.slice(0, 77)}...` : summary,
      details: [],
      tone: "neutral"
    };
  return digest;
}

export function digestToolCall(
  tool: ToolCallAudit,
  evidence?: AiopsDiagnosticEvidence
): EvidenceDigest {
  if (tool.errorMessage)
    return { headline: `调用失败：${tool.errorMessage}`, details: [], tone: "failed" };
  const raw = typeof tool.resultSummary === "string" ? tool.resultSummary : "";
  const fromResult = digestByTool(tool.toolName, unwrap(parseJson(raw) ?? raw));
  if (!evidence) return fromResult;
  const fromEvidence = digestEvidence(evidence);
  if (fromEvidence.details.length === 0 && fromResult.details.length > 0)
    return {
      headline: fromEvidence.headline,
      details: fromResult.details,
      tone: fromEvidence.tone
    };
  return fromEvidence;
}

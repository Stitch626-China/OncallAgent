import { describe, expect, it } from "vitest";

import type { AiopsDiagnosticEvidence, ToolCallAudit } from "@agent-java/api-contracts";

import { digestEvidence, digestToolCall } from "../src/aiops/evidenceDigest";

function mcp(payload: unknown): Record<string, unknown> {
  return { content: [{ type: "text", text: JSON.stringify(payload) }] };
}

function evidence(
  source: string,
  payload: Record<string, unknown>,
  summary = ""
): AiopsDiagnosticEvidence {
  return {
    id: "evidence_1",
    taskId: "diagnostic_1",
    stepId: "step_1",
    toolCallId: "tool_1",
    kind: source === "SearchLog" ? "log" : "metric",
    source,
    summary,
    payload,
    createdAt: "2026-01-01T00:00:00.000Z"
  };
}

function tool(overrides: Partial<ToolCallAudit> = {}): ToolCallAudit {
  return {
    id: "tool_1",
    ownerUserId: "user_1",
    sessionId: null,
    diagnosticTaskId: "diagnostic_1",
    toolName: "SearchLog",
    status: "completed",
    arguments: {},
    resultSummary: null,
    errorMessage: null,
    startedAt: "2026-01-01T00:00:00.000Z",
    completedAt: "2026-01-01T00:00:01.000Z",
    durationMs: 1000,
    createdAt: "2026-01-01T00:00:00.000Z",
    ...overrides
  };
}

describe("evidence digest", () => {
  it("reads aggregate zero as evidence that does not support the root cause", () => {
    const digest = digestEvidence(
      evidence("SearchLog", { result: mcp([{ total: 0, err_cnt: 0, slow_cnt: 0 }]) })
    );

    expect(digest.headline).toContain("聚合结果为 0");
    expect(digest.tone).toBe("empty");
    expect(digest.details.join(" ")).toContain("total：0");
    expect(digest.details.join(" ")).not.toContain("共返回");
  });

  it("reads index status instead of hiding structured data", () => {
    const digest = digestEvidence(
      evidence("DescribeIndex", {
        result: mcp({ status: true, fields: [{ fieldName: "service" }, { fieldName: "level" }] })
      })
    );

    expect(digest.headline).toBe("索引已开启");
    expect(digest.details.join(" ")).toContain("service、level");
  });

  it("keeps readable log samples from JSON-string arrays", () => {
    const digest = digestEvidence(
      evidence("SearchLog", {
        result: mcp([
          JSON.stringify({ level: "ERROR", service: "checkout", message: "request timeout" })
        ])
      })
    );

    expect(digest.headline).toBe("命中 1 条日志");
    expect(digest.details.join(" ")).toContain("request timeout");
    expect(digest.details.join(" ")).not.toContain("LogJson");
  });

  it("falls back to the persisted human summary without exposing raw payload", () => {
    const digest = digestEvidence(
      evidence("SearchLog", { raw: "RAW_PAYLOAD_MARKER" }, "告警窗口中出现请求超时")
    );

    expect(digest.headline).toBe("告警窗口中出现请求超时");
    expect(digest.details).toEqual([]);
  });

  it("labels failed tool calls with the failure reason", () => {
    const digest = digestToolCall(tool({ status: "failed", errorMessage: "MCP 调用超时" }));

    expect(digest.tone).toBe("failed");
    expect(digest.headline).toContain("MCP 调用超时");
  });
});

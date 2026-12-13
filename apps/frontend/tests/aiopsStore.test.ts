import { createPinia, setActivePinia } from "pinia";
import { afterEach, describe, expect, it } from "vitest";

import type {
  AiopsDiagnosticEvidenceChain,
  AiopsDiagnosticSummary,
  SseEvent
} from "@agent-java/api-contracts";

import type { AiopsClient } from "../src/aiops/aiopsClient";
import { setAiopsClientFactoryForTests, useAiopsStore } from "../src/stores/aiops";

const task = (overrides: Partial<AiopsDiagnosticSummary> = {}): AiopsDiagnosticSummary => ({
  id: "diagnostic_1",
  ownerUserId: "user_1",
  status: "accepted",
  query: "Investigate elevated API latency",
  inputPayload: { query: "Investigate elevated API latency", alert: {} },
  resultPayload: {},
  createdAt: "2026-07-10T00:00:00.000Z",
  updatedAt: "2026-07-10T00:00:00.000Z",
  completedAt: null,
  archivedAt: null,
  reports: [],
  ...overrides
});

const chain = (): AiopsDiagnosticEvidenceChain => ({
  task: task({
    completedAt: "2026-07-10T00:00:04.000Z",
    reports: [{
      id: "report_1",
      title: "AIOps evidence-based diagnostic report",
      content: "## Finding\n\nThe API was slow.",
      payload: {},
      evidenceIds: ["evidence_1"],
      createdAt: "2026-07-10T00:00:04.000Z"
    }],
    status: "succeeded"
  }),
  steps: [{
    id: "step_1",
    taskId: "diagnostic_1",
    sequence: 1,
    phase: "planner",
    status: "completed",
    payload: {},
    createdAt: "2026-07-10T00:00:01.000Z"
  }],
  toolCalls: [{
    id: "tool_1",
    ownerUserId: "user_1",
    sessionId: null,
    diagnosticTaskId: "diagnostic_1",
    toolName: "SearchLog",
    status: "completed",
    arguments: { query: "latency" },
    resultSummary: "Found latency spike.",
    errorMessage: null,
    startedAt: "2026-07-10T00:00:01.000Z",
    completedAt: "2026-07-10T00:00:02.000Z",
    durationMs: 50,
    createdAt: "2026-07-10T00:00:01.000Z"
  }],
  evidence: [{
    id: "evidence_1",
    taskId: "diagnostic_1",
    stepId: "step_1",
    toolCallId: "tool_1",
    kind: "log",
    source: "SearchLog",
    summary: "Latency spike at 10:00.",
    payload: { matched: 1 },
    createdAt: "2026-07-10T00:00:02.000Z"
  }],
  reports: [{
    id: "report_1",
    title: "AIOps evidence-based diagnostic report",
    content: "## Finding\n\nThe API was slow.",
    payload: {},
    evidenceIds: ["evidence_1"],
    createdAt: "2026-07-10T00:00:04.000Z"
  }],
  reportEvidenceLinks: [{
    id: "link_1",
    taskId: "diagnostic_1",
    reportId: "report_1",
    evidenceId: "evidence_1",
    createdAt: "2026-07-10T00:00:04.000Z"
  }],
  checkpoints: []
});

const events: readonly SseEvent[] = [
  {
    id: "event_1",
    type: "task.status",
    channel: "aiops",
    timestamp: "2026-07-10T00:00:01.000Z",
    task: { id: "diagnostic_1", status: "running", progress: 15, message: "Planner: retrieving SOP evidence." }
  },
  {
    id: "event_2",
    type: "tool.call",
    channel: "aiops",
    timestamp: "2026-07-10T00:00:02.000Z",
    toolCall: { id: "tool_1", name: "SearchLog", status: "completed", output: { matches: 1 } }
  },
  {
    id: "event_3",
    type: "reference.source",
    channel: "aiops",
    timestamp: "2026-07-10T00:00:02.000Z",
    reference: { id: "reference_1", title: "Latency runbook", sourceType: "knowledge-base", score: 0.92 }
  },
  {
    id: "event_4",
    type: "report",
    channel: "aiops",
    timestamp: "2026-07-10T00:00:04.000Z",
    report: { id: "report_1", title: "AIOps evidence-based diagnostic report", content: "## Finding\n\nThe API was slow.", format: "markdown" }
  },
  { id: "event_5", type: "complete", channel: "aiops", timestamp: "2026-07-10T00:00:04.000Z" }
];

afterEach(() => setAiopsClientFactoryForTests(null));

describe("AIOps store", () => {
  it("keeps history newest first on loading, selection and reconciliation", async () => {
    const older = task({ id: "old", updatedAt: "2026-07-10T00:00:00Z" });
    const newer = task({ id: "new", updatedAt: "2026-07-11T08:00:00+08:00" });
    const client = fakeClient();
    client.listDiagnostics = async () => ({ items: [older, newer], hasMore: false, nextOffset: null });
    client.getEvidenceChain = async () => ({ ...chain(), task: older });
    setAiopsClientFactoryForTests(() => client);
    setActivePinia(createPinia());
    const store = useAiopsStore();
    await store.initialize();
    expect(store.history.map(item => item.id)).toEqual(["new", "old"]);
    await store.selectDiagnostic("old");
    expect(store.history.map(item => item.id)).toEqual(["new", "old"]);
    await store.runDiagnostic("Investigate elevated API latency");
    expect(store.history.map(item => item.id)).toEqual(["new", "old"]);
  });

  it("creates a diagnostic, projects shared SSE events, and reconciles its persisted evidence chain", async () => {
    setAiopsClientFactoryForTests(() => fakeClient());
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.initialize();
    await store.runDiagnostic("Investigate elevated API latency", { severity: "high" });

    expect(store.activeDiagnosticId).toBe("diagnostic_1");
    expect(store.liveEvents.map((event) => event.type)).toEqual(events.map((event) => event.type));
    expect(store.evidenceChain?.reports[0]?.evidenceIds).toEqual(["evidence_1"]);
    expect(store.isRunning).toBe(false);
  });

  it("loads the selected persisted evidence chain from the server-backed history", async () => {
    setAiopsClientFactoryForTests(() => fakeClient());
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.initialize();
    await store.selectDiagnostic("diagnostic_1");

    expect(store.history[0]).toMatchObject({ id: "diagnostic_1", status: "succeeded" });
    expect(store.evidenceChain?.evidence[0]?.summary).toContain("Latency spike");
  });

  it("surfaces a streamed diagnostic error without inventing a completed report", async () => {
    const failed: SseEvent = {
      id: "event_error",
      type: "error",
      channel: "aiops",
      timestamp: "2026-07-10T00:00:02.000Z",
      error: { code: "SYSTEM_UNAVAILABLE", category: "system", httpStatus: 503, message: "CLS unavailable." }
    };
    setAiopsClientFactoryForTests(() => fakeClient({ streamed: [failed] }));
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.runDiagnostic("Inspect logs");

    expect(store.errorMessage).toBe("服务暂时不可用，请稍后重试。");
    expect(store.liveEvents).toEqual([failed]);
  });

  it("loads the next history page and de-duplicates overlapping items", async () => {
    const older = task({ id: "older", updatedAt: "2026-07-10T00:00:00Z" });
    const newer = task({ id: "newer", updatedAt: "2026-07-11T00:00:00Z" });
    const client = fakeClient();
    client.listDiagnostics = async (options = {}) =>
      (options.offset ?? 0) === 0
        ? { items: [newer], hasMore: true, nextOffset: 1 }
        : { items: [older, newer], hasMore: false, nextOffset: null };
    setAiopsClientFactoryForTests(() => client);
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.initialize();
    expect(store.historyHasMore).toBe(true);
    await store.loadMoreHistory();

    expect(store.history.map((item) => item.id)).toEqual(["newer", "older"]);
    expect(store.historyHasMore).toBe(false);
  });

  it("toggles archived filtering and refreshes history and cases", async () => {
    const client = fakeClient();
    const requested: boolean[] = [];
    client.listDiagnostics = async (options = {}) => {
      requested.push(options.includeArchived ?? false);
      return { items: [], hasMore: false, nextOffset: null };
    };
    client.listDiagnosticCases = async (options = {}) => {
      requested.push(options.includeArchived ?? false);
      return { items: [] };
    };
    setAiopsClientFactoryForTests(() => client);
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.initialize();
    await store.setShowArchived(true);

    expect(store.showArchived).toBe(true);
    expect(requested.filter(Boolean).length).toBeGreaterThanOrEqual(2);
  });

  it("archives the active diagnostic and leaves local state unchanged on failure", async () => {
    const client = fakeClient();
    client.getEvidenceChain = async () => ({
      ...chain(),
      task: task({ status: "succeeded", archivedAt: null })
    });
    client.archiveDiagnostic = async (diagnosticId) => ({
      taskId: diagnosticId,
      archivedAt: "2026-07-12T00:00:00Z"
    });
    setAiopsClientFactoryForTests(() => client);
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.initialize();
    await store.selectDiagnostic("diagnostic_1");
    await store.archiveDiagnostic("diagnostic_1");
    expect(store.activeTask?.archivedAt).toBe("2026-07-12T00:00:00Z");

    client.unarchiveDiagnostic = async () => {
      throw new Error("archive failed");
    };
    await expect(store.unarchiveDiagnostic("diagnostic_1")).rejects.toThrow();
    expect(store.activeTask?.archivedAt).toBe("2026-07-12T00:00:00Z");
    expect(store.errorMessage).not.toBeNull();
  });

  it("soft deletes the active diagnostic and clears selection", async () => {
    const client = fakeClient();
    let deleted: string | null = null;
    client.deleteDiagnostic = async (diagnosticId) => {
      deleted = diagnosticId;
      return { taskId: diagnosticId, deletedAt: "2026-07-12T00:00:00Z" };
    };
    client.listDiagnostics = async () => ({ items: [], hasMore: false, nextOffset: null });
    setAiopsClientFactoryForTests(() => client);
    setActivePinia(createPinia());
    const store = useAiopsStore();

    await store.initialize();
    await store.selectDiagnostic("diagnostic_1");
    await store.deleteDiagnostic("diagnostic_1");

    expect(deleted).toBe("diagnostic_1");
    expect(store.activeDiagnosticId).toBeNull();
    expect(store.activeTask).toBeNull();
    expect(store.evidenceChain).toBeNull();
    expect(store.history).toEqual([]);

    client.deleteDiagnostic = async () => {
      throw new Error("delete failed");
    };
    await expect(store.deleteDiagnostic("diagnostic_1")).rejects.toThrow();
    expect(store.errorMessage).not.toBeNull();
  });
});

function fakeClient(options: { readonly streamed?: readonly SseEvent[] } = {}): AiopsClient {
  return {
    archiveDiagnostic: async (diagnosticId) => ({ taskId: diagnosticId, archivedAt: "2026-07-12T00:00:00Z" }),
    createDiagnostic: async () => task(),
    deleteDiagnostic: async (diagnosticId) => ({ taskId: diagnosticId, deletedAt: "2026-07-12T00:00:00Z" }),
    getEvidenceChain: async () => chain(),
    listActiveAlerts: async () => ({ items: [] }),
    listDiagnosticCases: async () => ({ items: [] }),
    listDiagnostics: async () => ({ items: [task()], hasMore: false, nextOffset: null }),
    streamDiagnostic: async function* (): AsyncIterable<SseEvent> {
      for (const event of options.streamed ?? events) yield event;
    },
    unarchiveDiagnostic: async (diagnosticId) => ({ taskId: diagnosticId, archivedAt: null })
  };
}

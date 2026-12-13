// @vitest-environment jsdom

import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { AiopsDiagnosticSummary } from "@agent-java/api-contracts";

import type { AiopsClient } from "../src/aiops/aiopsClient";
import { setAiopsClientFactoryForTests, useAiopsStore } from "../src/stores/aiops";
import AiopsView from "../src/views/AiopsView.vue";

vi.mock("vue-router", () => ({ useRouter: () => ({ push: vi.fn() }) }));

const task = (overrides: Partial<AiopsDiagnosticSummary> = {}): AiopsDiagnosticSummary => ({
  id: "diagnostic_1",
  ownerUserId: "user_1",
  status: "succeeded",
  query: "诊断",
  inputPayload: {},
  resultPayload: {},
  createdAt: "2026-07-10T00:00:00.000Z",
  updatedAt: "2026-07-10T00:00:02.000Z",
  completedAt: "2026-07-10T00:00:02.000Z",
  archivedAt: null,
  reports: [],
  ...overrides
});

function fakeClient(deleted: string[]): AiopsClient {
  return {
    archiveDiagnostic: async (diagnosticId) => ({ taskId: diagnosticId, archivedAt: null }),
    createDiagnostic: async () => task(),
    deleteDiagnostic: async (diagnosticId) => {
      deleted.push(diagnosticId);
      return { taskId: diagnosticId, deletedAt: "2026-07-12T00:00:00Z" };
    },
    getEvidenceChain: async () => ({
      task: task(),
      steps: [],
      toolCalls: [],
      evidence: [],
      reports: [],
      reportEvidenceLinks: [],
      checkpoints: []
    }),
    listActiveAlerts: async () => ({ items: [] }),
    listDiagnosticCases: async () => ({ items: [] }),
    listDiagnostics: async () => ({ items: [], hasMore: false, nextOffset: null }),
    streamDiagnostic: async function* () {},
    unarchiveDiagnostic: async (diagnosticId) => ({ taskId: diagnosticId, archivedAt: null })
  };
}

function mountView(deleted: string[]) {
  const pinia = createPinia();
  setActivePinia(pinia);
  setAiopsClientFactoryForTests(() => fakeClient(deleted));
  const store = useAiopsStore();
  store.activeDiagnosticId = "diagnostic_1";
  store.activeTask = task();
  const wrapper = mount(AiopsView, {
    global: {
      plugins: [pinia],
      stubs: {
        ActiveAlertList: true,
        AiopsCaseLibrary: true,
        AiopsEvidenceChain: true,
        AiopsHistory: true,
        AiopsReportPanel: true,
        AiopsRunForm: true,
        AiopsTimeline: true,
        AppErrorState: true,
        AppLoadingState: true,
        AsyncStatusBadge: true
      }
    }
  });
  return { store, wrapper };
}

describe("AiopsView delete", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ ok: true, data: { items: [] } }))));
  });

  afterEach(() => {
    setAiopsClientFactoryForTests(null);
    vi.restoreAllMocks();
  });

  it("does not delete when the confirmation is cancelled", async () => {
    const deleted: string[] = [];
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    const { store, wrapper } = mountView(deleted);
    await flushPromises();

    await wrapper.get(".aiops-view__delete").trigger("click");

    expect(confirm).toHaveBeenCalledOnce();
    expect(deleted).toEqual([]);
    expect(store.activeTask?.id).toBe("diagnostic_1");
  });

  it("deletes the active diagnostic after confirmation", async () => {
    const deleted: string[] = [];
    vi.spyOn(window, "confirm").mockReturnValue(true);
    const { store, wrapper } = mountView(deleted);
    await flushPromises();

    await wrapper.get(".aiops-view__delete").trigger("click");
    await flushPromises();

    expect(deleted).toEqual(["diagnostic_1"]);
    expect(store.activeTask).toBeNull();
    expect(store.evidenceChain).toBeNull();
  });
});

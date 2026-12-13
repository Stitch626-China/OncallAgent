import type {
  AiopsDiagnosticArchiveResponse,
  AiopsDiagnosticCaseListResponse,
  AiopsDiagnosticDeleteResponse,
  BackgroundJob,
  ActiveAlertListResponse,
  AiopsDiagnosticEvidenceChain,
  AiopsDiagnosticHistoryResponse,
  AiopsDiagnosticSummary,
  CreateAiopsDiagnosticRequest,
  ListAiopsDiagnosticCasesOptions,
  ListAiopsDiagnosticsOptions,
  SseEvent
} from "@agent-java/api-contracts";

import { AUTH_TOKEN_STORAGE_KEY } from "../authClient";
import { createApiClient } from "../api/apiClient";
import { createSseClient } from "../api/sseClient";
import { API_BASE_URL } from "../config";

export interface AiopsClient {
  archiveDiagnostic(diagnosticId: string): Promise<AiopsDiagnosticArchiveResponse>;
  cancelBackgroundJob?(jobId: string): Promise<BackgroundJob>;
  createDiagnostic(request: CreateAiopsDiagnosticRequest): Promise<AiopsDiagnosticSummary>;
  deleteDiagnostic(diagnosticId: string): Promise<AiopsDiagnosticDeleteResponse>;
  getEvidenceChain(diagnosticId: string): Promise<AiopsDiagnosticEvidenceChain>;
  listActiveAlerts(): Promise<ActiveAlertListResponse>;
  listDiagnosticCases(options?: ListAiopsDiagnosticCasesOptions): Promise<AiopsDiagnosticCaseListResponse>;
  listDiagnostics(options?: ListAiopsDiagnosticsOptions): Promise<AiopsDiagnosticHistoryResponse>;
  streamDiagnostic(diagnosticId: string): AsyncIterable<SseEvent>;
  unarchiveDiagnostic(diagnosticId: string): Promise<AiopsDiagnosticArchiveResponse>;
}

export interface CreateAiopsClientOptions {
  readonly baseUrl?: string;
  readonly fetchImpl?: typeof fetch;
  readonly getAccessToken?: () => string | null;
}

export function createAiopsClient(options: CreateAiopsClientOptions = {}): AiopsClient {
  const getAccessToken = options.getAccessToken ?? (() => window.localStorage.getItem(AUTH_TOKEN_STORAGE_KEY));
  const transportOptions = {
    baseUrl: options.baseUrl ?? API_BASE_URL,
    ...(options.fetchImpl === undefined ? {} : { fetchImpl: options.fetchImpl }),
    getAccessToken
  };
  const api = createApiClient(transportOptions);
  const sse = createSseClient(transportOptions);

  return {
    archiveDiagnostic: (diagnosticId) =>
      api.request<AiopsDiagnosticArchiveResponse>(`/aiops/diagnostics/${diagnosticId}:archive`, {
        method: "POST"
      }),
    cancelBackgroundJob: (jobId) =>
      api.request<BackgroundJob>(`/background-jobs/${jobId}:cancel`, { method: "POST" }),
    createDiagnostic: (request) => api.request<AiopsDiagnosticSummary>("/aiops/diagnostics", {
      body: JSON.stringify(request),
      method: "POST"
    }),
    deleteDiagnostic: (diagnosticId) =>
      api.request<AiopsDiagnosticDeleteResponse>(`/aiops/diagnostics/${diagnosticId}`, {
        method: "DELETE"
      }),
    getEvidenceChain: (diagnosticId) =>
      api.request<AiopsDiagnosticEvidenceChain>(`/aiops/diagnostics/${diagnosticId}/evidence-chain`),
    listActiveAlerts: () => api.request<ActiveAlertListResponse>("/aiops/alerts/active"),
    listDiagnosticCases: (options = {}) => {
      const params = new URLSearchParams();
      if (options.includeArchived) params.set("includeArchived", "true");
      const query = params.toString();
      return api.request<AiopsDiagnosticCaseListResponse>(
        `/aiops/diagnostic-cases${query.length > 0 ? `?${query}` : ""}`
      );
    },
    listDiagnostics: (options = {}) => {
      const params = new URLSearchParams();
      if (options.limit !== undefined) params.set("limit", String(options.limit));
      if (options.offset !== undefined) params.set("offset", String(options.offset));
      if (options.includeArchived) params.set("includeArchived", "true");
      const query = params.toString();
      return api.request<AiopsDiagnosticHistoryResponse>(
        `/aiops/diagnostics${query.length > 0 ? `?${query}` : ""}`
      );
    },
    streamDiagnostic: (diagnosticId) => sse.stream(`/aiops/diagnostics/${diagnosticId}:stream`, { method: "POST" }),
    unarchiveDiagnostic: (diagnosticId) =>
      api.request<AiopsDiagnosticArchiveResponse>(`/aiops/diagnostics/${diagnosticId}:unarchive`, {
        method: "POST"
      })
  };
}

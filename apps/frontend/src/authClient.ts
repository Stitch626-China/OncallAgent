import type {
  AuthTokenResponse,
  AuthUser,
  LoginRequest,
  LogoutResponse,
  RegisterRequest
} from "@agent-java/api-contracts";

import { createApiClient } from "./api/apiClient";
import { API_BASE_URL } from "./config";

export const AUTH_TOKEN_STORAGE_KEY = "super-ai.auth-token";

export interface AuthClient {
  currentUser(): Promise<AuthUser>;
  login(request: LoginRequest): Promise<AuthTokenResponse>;
  logout(): Promise<void>;
  register(request: RegisterRequest): Promise<AuthTokenResponse>;
}

export interface CreateAuthClientOptions {
  readonly baseUrl?: string;
  readonly fetchImpl?: typeof fetch;
  readonly storage?: Storage;
}

export function createAuthClient(options: CreateAuthClientOptions = {}): AuthClient {
  const storage = options.storage ?? window.localStorage;
  const api = createApiClient({
    baseUrl: options.baseUrl ?? API_BASE_URL,
    ...(options.fetchImpl === undefined ? {} : { fetchImpl: options.fetchImpl }),
    getAccessToken: () => storage.getItem(AUTH_TOKEN_STORAGE_KEY)
  });

  async function authenticate(
    path: "/auth/login" | "/auth/register",
    request: LoginRequest | RegisterRequest
  ): Promise<AuthTokenResponse> {
    const result = await api.request<AuthTokenResponse>(path, {
      method: "POST",
      body: JSON.stringify(request)
    });
    storage.setItem(AUTH_TOKEN_STORAGE_KEY, result.accessToken);
    return result;
  }

  return {
    currentUser: () => api.request<AuthUser>("/auth/me"),
    login: (request) => authenticate("/auth/login", request),
    logout: async () => {
      await api.request<LogoutResponse>("/auth/logout", { method: "POST" });
      storage.removeItem(AUTH_TOKEN_STORAGE_KEY);
    },
    register: (request) => authenticate("/auth/register", request)
  };
}

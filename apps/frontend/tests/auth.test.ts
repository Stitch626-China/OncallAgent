import { describe, expect, it } from "vitest";

import { createAuthClient } from "../src/authClient";
import { ApiClientError } from "../src/api/apiClient";
import { resolveApiBaseUrl } from "../src/config";

class MemoryStorage implements Storage {
  private readonly values = new Map<string, string>();

  get length(): number {
    return this.values.size;
  }

  clear(): void {
    this.values.clear();
  }

  getItem(key: string): string | null {
    return this.values.get(key) ?? null;
  }

  key(index: number): string | null {
    return Array.from(this.values.keys())[index] ?? null;
  }

  removeItem(key: string): void {
    this.values.delete(key);
  }

  setItem(key: string, value: string): void {
    this.values.set(key, value);
  }
}

describe("auth client", () => {
  it("resolves configured API base URL without trailing slashes", () => {
    expect(resolveApiBaseUrl(" http://127.0.0.1:8000/ ")).toBe("http://127.0.0.1:8000");
  });

  it("stores bearer token and sends it on authenticated requests", async () => {
    const requests: RequestInit[] = [];
    const storage = new MemoryStorage();
    const client = createAuthClient({
      baseUrl: "https://api.example.test",
      storage,
      fetchImpl: async (_input, init) => {
        requests.push(init ?? {});
        return new Response(
          JSON.stringify({
            ok: true,
            data: {
              user: {
                id: "user_1",
                email: "timi@example.com",
                displayName: "Timi",
                createdAt: "2026-07-08T00:00:00.000Z"
              },
              accessToken: "token-1",
              tokenType: "bearer"
            },
            meta: { requestId: "req_1" }
          }),
          { status: 200, headers: { "content-type": "application/json" } }
        );
      }
    });

    await client.login({ email: "timi@example.com", password: "correct horse battery staple" });
    await client.currentUser();

    expect(storage.getItem("super-ai.auth-token")).toBe("token-1");
    expect(new Headers(requests[1]?.headers).get("Authorization")).toBe("Bearer token-1");
  });

  it("reuses shared transport errors on failed login without persisting a token", async () => {
    const storage = new MemoryStorage();
    const client = createAuthClient({
      baseUrl: "https://api.example.test",
      storage,
      fetchImpl: async () =>
        new Response(
          JSON.stringify({
            ok: false,
            error: {
              code: "AUTH_INVALID_CREDENTIALS",
              category: "auth",
              httpStatus: 401,
              message: "Invalid email or password."
            },
            meta: { requestId: "req_2" }
          }),
          { status: 401, headers: { "content-type": "application/json" } }
        )
    });

    const failure = await client
      .login({ email: "timi@example.com", password: "wrong" })
      .then(() => null, (error: unknown) => error);

    expect(failure).toBeInstanceOf(ApiClientError);
    expect(failure).toMatchObject({
      status: 401,
      error: { code: "AUTH_INVALID_CREDENTIALS", message: "Invalid email or password." }
    });
    expect(storage.getItem("super-ai.auth-token")).toBeNull();
  });

  it("normalizes malformed auth error bodies into shared safe errors", async () => {
    const storage = new MemoryStorage();
    const client = createAuthClient({
      baseUrl: "https://api.example.test",
      storage,
      fetchImpl: async () => new Response("upstream exploded", { status: 502 })
    });

    await expect(client.currentUser()).rejects.toMatchObject({
      name: "ApiClientError",
      status: 502,
      error: {
        code: "SYSTEM_UNAVAILABLE",
        category: "system",
        httpStatus: 502,
        message: "服务暂时不可用，请稍后重试。"
      }
    });
  });

  it("removes the persisted token after logout succeeds", async () => {
    const storage = new MemoryStorage();
    storage.setItem("super-ai.auth-token", "token-1");
    const client = createAuthClient({
      baseUrl: "https://api.example.test",
      storage,
      fetchImpl: async () =>
        new Response(JSON.stringify({ ok: true, data: {}, meta: { requestId: "req_3" } }), {
          status: 200,
          headers: { "content-type": "application/json" }
        })
    });

    await client.logout();

    expect(storage.getItem("super-ai.auth-token")).toBeNull();
  });
});

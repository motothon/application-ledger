import { describe, expect, it, vi } from "vitest";

import type { Session } from "@/auth/session";

import { handleBff } from "./handle";

const app = "http://localhost:5678";
const backend = "http://127.0.0.1:5671";

function session(overrides: Partial<Session> = {}): Session {
  return {
    accessToken: "old-access-token",
    refreshToken: "old-refresh-token",
    idToken: "old-id-token",
    accessExpiresAtMs: 1_000,
    name: "申請 一郎",
    roles: ["applicant"],
    ...overrides,
  };
}

function request(url: string, method: string, headers: Record<string, string> = {}, body?: string): Request {
  return new Request(url, { method, headers, body });
}

describe("BFF の中継", () => {
  it("ちょうど切れる時刻とその後は更新したトークンを使い、その前は今のトークンを使う", async () => {
    const current = session();
    const refresh = vi.fn(async () => session({ accessToken: "new-access-token", accessExpiresAtMs: 61_000 }));
    const calls: Array<{ url: string; authorization: string | null }> = [];
    const fetchImpl = vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, authorization: new Headers(init.headers).get("authorization") });
      return new Response(JSON.stringify({ id: 1 }), { status: 200, headers: { "content-type": "application/json" } });
    });

    await handleBff(request(`${app}/bff/applications/1`, "GET"), deps(current, 999, refresh, fetchImpl));
    await handleBff(request(`${app}/bff/applications/1`, "GET"), deps(current, 1_000, refresh, fetchImpl));
    await handleBff(request(`${app}/bff/applications/1`, "GET"), deps(current, 1_001, refresh, fetchImpl));

    expect(calls.map((call) => call.authorization)).toEqual([
      "Bearer old-access-token",
      "Bearer new-access-token",
      "Bearer new-access-token",
    ]);
    expect(refresh).toHaveBeenCalledTimes(2);
    expect(calls.every((call) => call.url === `${backend}/applications/1`)).toBe(true);
  });

  it("更新に失敗したら 401 で backend を呼ばず、本文にトークンを出さない", async () => {
    const spy = vi.spyOn(console, "error").mockImplementation(() => {});
    const fetchImpl = vi.fn();
    const refresh = vi.fn(async () => {
      throw new Error("boom old-access-token old-refresh-token");
    });
    const result = await handleBff(
      request(`${app}/bff/applications`, "GET"),
      deps(session(), 1_000, refresh, fetchImpl),
    );
    expect(result.status).toBe(401);
    expect(result.clearSession).toBe(true);
    expect(fetchImpl).not.toHaveBeenCalled();
    expect(new TextDecoder().decode(result.body)).not.toContain("old-access-token");
    expect(spy.mock.calls.map((call) => call.join(" ")).join("\n")).not.toContain("old-refresh-token");
    spy.mockRestore();
  });

  it("セッションが無いときは 401 で、backend を呼ばずに Cookie を捨てさせる", async () => {
    const fetchImpl = vi.fn();
    const refresh = vi.fn();
    const result = await handleBff(request(`${app}/bff/applications`, "GET"), {
      ...deps(session(), 1_000, refresh, fetchImpl),
      session: null,
    });
    expect(result.status).toBe(401);
    expect(result.clearSession).toBe(true);
    expect(refresh).not.toHaveBeenCalled();
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it("POST の Origin が違う、または無いときは 403 で backend を呼ばない", async () => {
    const fetchImpl = vi.fn();
    const current = session({ accessExpiresAtMs: 5_000 });
    const missing = await handleBff(
      request(`${app}/bff/applications`, "POST", { "content-type": "application/json" }, "{}"),
      deps(current, 1_000, vi.fn(), fetchImpl),
    );
    const wrong = await handleBff(
      request(
        `${app}/bff/applications`,
        "POST",
        { origin: "http://evil.test", "content-type": "application/json" },
        "{}",
      ),
      deps(current, 1_000, vi.fn(), fetchImpl),
    );
    expect(missing.status).toBe(403);
    expect(wrong.status).toBe(403);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it("ブラウザの Cookie と Authorization は渡さず、セッションのトークンだけを付ける（X-Operator-Name は送らない）", async () => {
    const fetchImpl = vi.fn<(url: string, init: RequestInit) => Promise<Response>>(async () =>
      new Response("{}", { status: 201, headers: { "content-type": "application/json" } }),
    );
    const result = await handleBff(
      request(
        `${app}/bff/applications`,
        "POST",
        {
          origin: app,
          "content-type": "application/json",
          accept: "application/json",
          cookie: "ledger_session=browser-cookie",
          authorization: "Bearer stolen",
          "x-operator-name": "forged",
        },
        "{\"title\":\"a\"}",
      ),
      deps(session({ accessExpiresAtMs: 5_000 }), 1_000, vi.fn(), fetchImpl),
    );
    expect(result.status).toBe(201);
    expect(fetchImpl).toHaveBeenCalled();
    const init = fetchImpl.mock.calls[0][1];
    const headers = new Headers(init.headers);
    expect(headers.get("authorization")).toBe("Bearer old-access-token");
    expect(headers.get("cookie")).toBeNull();
    expect(headers.get("authorization")).not.toContain("stolen");
    expect(headers.get("x-operator-name")).toBeNull();
    expect([...headers.keys()].sort()).toEqual(["accept", "authorization", "content-type"]);
    expect(init.redirect).toBe("manual");
    expect(new TextDecoder().decode(init.body as Uint8Array)).toBe("{\"title\":\"a\"}");
    expect(new TextDecoder().decode(result.body)).not.toContain("old-access-token");
    expect(fetchImpl.mock.calls[0][0]).toBe(`${backend}/applications`);
  });

  it("危険なパスや backend のリダイレクトでは先へ進まない", async () => {
    const fetchImpl = vi.fn(async () =>
      new Response("", { status: 302, headers: { location: "http://evil.test/secret" } }),
    );
    const blocked = await handleBff(
      request("http://localhost:5678/bff/applications/..%2F..%2Fsecret", "GET"),
      deps(session({ accessExpiresAtMs: 5_000 }), 1_000, vi.fn(), fetchImpl),
    );
    expect(blocked.status).toBe(400);
    expect(fetchImpl).not.toHaveBeenCalled();

    const redirected = await handleBff(
      request(`${app}/bff/applications/4`, "GET"),
      deps(session({ accessExpiresAtMs: 5_000 }), 1_000, vi.fn(), fetchImpl),
    );
    expect(redirected.status).toBe(502);
    expect(fetchImpl).toHaveBeenCalledTimes(1);
    expect(new TextDecoder().decode(redirected.body)).not.toContain("evil.test");
  });
});

function deps(
  current: Session,
  nowMs: number,
  refresh: (session: Session) => Promise<Session | null>,
  fetchImpl: (url: string, init: RequestInit) => Promise<Response>,
) {
  return {
    nowMs,
    appBaseUrl: app,
    backendBaseUrl: backend,
    session: current,
    refresh,
    verify: async () => ({ name: "申請 一郎" }),
    fetchImpl,
  };
}

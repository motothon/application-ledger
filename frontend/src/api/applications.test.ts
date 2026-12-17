import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { changeApplicationStatus, getApplication, listApplications } from "./applications";

const redirect = vi.fn();

vi.mock("./unauthenticated", () => ({
  redirectIfUnauthenticated: (status: number, location: unknown) => redirect(status, location),
}));

function respond(status: number, body: unknown): void {
  vi.stubGlobal(
    "fetch",
    vi.fn(async () => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/problem+json" } })),
  );
}

beforeEach(() => {
  redirect.mockClear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("API の呼び出し", () => {
  it("401 はログインへ戻す処理に渡し、失敗として返す", async () => {
    respond(401, { status: 401, title: "Unauthorized", detail: "認証が必要です" });
    const result = await listApplications({ page: 0, size: 20 });
    expect(redirect).toHaveBeenCalledTimes(1);
    expect(redirect.mock.calls[0][0]).toBe(401);
    expect(result).toEqual({ ok: false, failure: { kind: "unauthorized" } });
  });

  it("403 は権限なしの失敗として返し、ログインへは戻さない", async () => {
    respond(403, { status: 403, title: "Forbidden", detail: "この操作をする権限がありません" });
    const detail = await getApplication(1);
    const change = await changeApplicationStatus({ id: 1, body: { toStatus: "IN_REVIEW", version: 0 } });
    expect(detail).toEqual({ ok: false, failure: { kind: "forbidden" } });
    expect(change).toEqual({ ok: false, failure: { kind: "forbidden" } });
    expect(redirect.mock.calls.every((call) => call[0] === 403)).toBe(true);
  });

  it("ブラウザは X-Operator-Name も Authorization も付けない", async () => {
    const fetchMock = vi.fn(async () => new Response("{}", { status: 403, headers: { "content-type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    await changeApplicationStatus({ id: 7, body: { toStatus: "IN_REVIEW", version: 0 } });
    const request = (fetchMock.mock.calls[0] as unknown as [Request])[0];
    expect(new URL(request.url).pathname).toBe("/bff/applications/7/status-changes");
    expect(request.headers.get("x-operator-name")).toBeNull();
    expect(request.headers.get("authorization")).toBeNull();
  });
});

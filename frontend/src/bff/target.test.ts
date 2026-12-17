import { describe, expect, it } from "vitest";

import { assessProxyRequest, backendUrl } from "./target";

describe("中継先", () => {
  it("一覧・登録・詳細・状態変更だけを、設定したオリジンの /applications に組む", () => {
    const list = assessProxyRequest("http://evil.test/bff/applications?page=1&size=20&status=RECEIVED&next=http://evil", "GET");
    expect(list.ok).toBe(true);
    if (list.ok && list.target.kind === "list") {
      expect(backendUrl("http://127.0.0.1:5671/ignored", list.target).href).toBe(
        "http://127.0.0.1:5671/applications?page=1&size=20&status=RECEIVED",
      );
    }
    const created = assessProxyRequest("http://localhost:5678/bff/applications", "POST");
    expect(created).toMatchObject({ ok: true, target: { kind: "create" } });
    const detail = assessProxyRequest("http://localhost:5678/bff/applications/15", "GET");
    expect(detail.ok).toBe(true);
    if (detail.ok && detail.target.kind === "detail") {
      expect(backendUrl("http://127.0.0.1:5671", detail.target).href).toBe("http://127.0.0.1:5671/applications/15");
    }
    const status = assessProxyRequest("http://localhost:5678/bff/applications/15/status-changes", "POST");
    expect(status).toMatchObject({ ok: true, target: { kind: "status", id: "15" } });
  });

  it(".. やエンコードした区切り、絶対 URL、別パスは拒む", () => {
    const rejected = [
      "http://localhost:5678/bff/applications/../admin",
      "http://localhost:5678/bff/applications/%2e%2e/admin",
      "http://localhost:5678/bff/applications/1%2Fadmin",
      "http://localhost:5678/bff/applications/%5cadmin",
      "http://localhost:5678/bff/https://evil.test/applications",
      "http://localhost:5678/bff/other",
      "http://localhost:5678/applications",
    ];
    for (const url of rejected) {
      expect(assessProxyRequest(url, "GET").ok).toBe(false);
    }
  });

  it("許可したパスでも GET と POST 以外、または向きが違うメソッドは 405", () => {
    expect(assessProxyRequest("http://localhost:5678/bff/applications", "DELETE")).toMatchObject({ ok: false, status: 405 });
    expect(assessProxyRequest("http://localhost:5678/bff/applications/1", "POST")).toMatchObject({ ok: false, status: 405 });
    expect(assessProxyRequest("http://localhost:5678/bff/applications/1/status-changes", "GET")).toMatchObject({
      ok: false,
      status: 405,
    });
  });
});

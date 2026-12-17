import { describe, expect, it } from "vitest";

import {
  failureFromNetwork,
  failureFromResponse,
  failureMessage,
  fieldsByName,
} from "./failure";

describe("エラーの出し分け", () => {
  it("409 は衝突で、読み直しを促す文になる", () => {
    const failure = failureFromResponse(409, { detail: "ほかの更新と重なりました。最新の内容を確認してください" });
    expect(failure.kind).toBe("conflict");
    expect(failureMessage(failure)).toContain("ほかの更新と重なったか、できない状態変更");
    expect(failureMessage(failure)).toContain("読み直して");
  });

  it("403 は権限がありません、401 はログインが必要と出し、backend の本文は使わない", () => {
    const forbidden = failureFromResponse(403, { detail: "この操作をする権限がありません" });
    expect(forbidden.kind).toBe("forbidden");
    expect(failureMessage(forbidden)).toBe("権限がありません。");
    const unauthorized = failureFromResponse(401, { detail: "認証が必要です" });
    expect(unauthorized.kind).toBe("unauthorized");
    expect(failureMessage(unauthorized)).toBe("ログインが必要です。");
  });

  it("404 は見つからない", () => {
    const failure = failureFromResponse(404, { detail: "申請が見つかりません" });
    expect(failure.kind).toBe("not-found");
    expect(failureMessage(failure)).toContain("見つかりません");
  });

  it("400 は field ごとの message を残す", () => {
    const failure = failureFromResponse(400, {
      detail: "入力内容を確認してください",
      errors: [
        { field: "title", message: "文字数が上限を超えています" },
        { field: "title", message: "後の方は捨てる" },
      ],
    });
    expect(failure.kind).toBe("invalid");
    expect(fieldsByName(failure)).toEqual({ title: "文字数が上限を超えています" });
    expect(failureMessage(failure)).toContain("入力内容を確認してください");
  });

  it("500 の detail はそのまま出し、スタックトレースは出さない", () => {
    const safe = failureFromResponse(500, { detail: "サーバーで問題が発生しました" });
    expect(failureMessage(safe)).toBe("サーバーで問題が発生しました");

    const stack = "java.lang.IllegalStateException: boom\n\tat com.example.Foo.bar(Foo.java:10)";
    const unsafe = failureFromResponse(500, { detail: stack });
    const message = failureMessage(unsafe);
    expect(message).toContain("サーバーで問題が起きました");
    expect(message).not.toContain("Foo.java");
    expect(message).not.toContain("IllegalStateException");
    expect(unsafe.detail).toBeUndefined();
  });

  it("通信エラーは状態コードのない失敗として出す", () => {
    expect(failureMessage(failureFromNetwork())).toContain("通信できないか");
  });
});

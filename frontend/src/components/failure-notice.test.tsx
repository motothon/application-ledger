import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { failureFromNetwork, failureFromResponse } from "@/api/failure";

import { FailureNotice } from "./failure-notice";

describe("エラー表示", () => {
  it("409 は衝突の文と最新を読み直すボタンを出す", () => {
    const failure = failureFromResponse(409, {
      detail: "ほかの更新と重なりました。最新の内容を確認してください",
    });
    render(<FailureNotice failure={failure} onReload={() => undefined} />);
    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("ほかの更新と重なったか、できない状態変更");
    expect(screen.getByRole("button", { name: "最新の内容を読み直す" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "もう一度読み込む" })).toBeNull();
  });

  it("403 は「権限がありません」と出し、読み直しボタンは出さない", () => {
    render(
      <FailureNotice
        failure={failureFromResponse(403, { detail: "この操作をする権限がありません" })}
        onReload={() => undefined}
      />,
    );
    expect(screen.getByRole("alert").textContent).toContain("権限がありません");
    expect(screen.queryByRole("button")).toBeNull();
  });

  it("404 は見つからないと出し、読み直しボタンは出さない", () => {
    render(
      <FailureNotice failure={failureFromResponse(404, { detail: "申請が見つかりません" })} />,
    );
    expect(screen.getByRole("alert").textContent).toContain("見つかりません");
    expect(screen.queryByRole("button")).toBeNull();
  });

  it("400 は field と message を出す", () => {
    render(
      <FailureNotice
        showFields
        failure={failureFromResponse(400, {
          detail: "入力内容を確認してください",
          errors: [{ field: "body", message: "必須です" }],
        })}
      />,
    );
    expect(screen.getByText("body: 必須です")).toBeTruthy();
  });

  it("500 の安全な detail は出し、スタックトレースは出さない", () => {
    const { unmount } = render(
      <FailureNotice
        failure={failureFromResponse(500, { detail: "サーバーで問題が発生しました" })}
        onReload={() => undefined}
      />,
    );
    expect(screen.getByRole("alert").textContent).toContain("サーバーで問題が発生しました");
    expect(screen.getByRole("button", { name: "もう一度読み込む" })).toBeTruthy();
    unmount();

    const stack = "java.lang.IllegalStateException: boom\n\tat com.example.Foo.bar(Foo.java:10)";
    render(<FailureNotice failure={failureFromResponse(500, { detail: stack })} />);
    const alert = screen.getByRole("alert").textContent ?? "";
    expect(alert).toContain("サーバーで問題が起きました");
    expect(alert).not.toContain("Foo.java");
    expect(alert).not.toContain("IllegalStateException");
  });

  it("通信エラーは画面用の文になる", () => {
    render(<FailureNotice failure={failureFromNetwork()} />);
    expect(screen.getByRole("alert").textContent).toContain("通信できないか");
  });
});

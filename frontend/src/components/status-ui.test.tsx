import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApplicationStatus } from "@/api/applications";
import { OperatorProvider } from "@/components/operator";
import { StatusChangePanel } from "@/components/status-change-panel";
import { StatusText } from "@/components/status-text";
import { STATUS_LABEL } from "@/domain/status";

function renderPanel(status: ApplicationStatus, version = 4, serverReasonError: string | null = null) {
  const onSubmit = vi.fn();
  render(
    <OperatorProvider>
      <StatusChangePanel
        status={status}
        version={version}
        pending={false}
        serverReasonError={serverReasonError}
        onSubmit={onSubmit}
      />
    </OperatorProvider>,
  );
  fireEvent.change(screen.getByLabelText("操作する人"), { target: { value: "  担当  " } });
  return onSubmit;
}

describe("状態の名前", () => {
  it("4つの状態を日本語で出す", () => {
    (Object.keys(STATUS_LABEL) as ApplicationStatus[]).forEach((status) => {
      const view = render(<StatusText status={status} />);
      expect(screen.getByText(STATUS_LABEL[status])).toBeTruthy();
      view.unmount();
    });
  });
});

describe("状態ごとのボタン", () => {
  it("受付では審査開始だけ", () => {
    const onSubmit = renderPanel("RECEIVED", 4);
    expect(screen.getByRole("button", { name: "審査開始" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "承認" })).toBeNull();
    expect(screen.queryByRole("button", { name: "差戻し" })).toBeNull();
    expect(screen.queryByRole("button", { name: "再提出" })).toBeNull();
    expect(screen.queryByLabelText("理由")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "審査開始" }));
    expect(onSubmit).toHaveBeenCalledWith({ toStatus: "IN_REVIEW", version: 4 }, "担当");
  });

  it("審査中では承認と差戻し。理由が空・空白だけ・全角空白なら送らない", () => {
    const onSubmit = renderPanel("IN_REVIEW", 2);
    expect(screen.getByRole("button", { name: "承認" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "差戻し" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "審査開始" })).toBeNull();
    expect(screen.queryByRole("button", { name: "再提出" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "差戻し" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("理由を入力してください")).toBeTruthy();

    fireEvent.change(screen.getByLabelText("理由"), { target: { value: "   " } });
    fireEvent.click(screen.getByRole("button", { name: "差戻し" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("理由は空白のみにはできません")).toBeTruthy();

    fireEvent.change(screen.getByLabelText("理由"), { target: { value: "　" } });
    fireEvent.click(screen.getByRole("button", { name: "差戻し" }));
    expect(onSubmit).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText("理由"), { target: { value: "あ".repeat(501) } });
    fireEvent.click(screen.getByRole("button", { name: "差戻し" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("理由は500文字以内で入力してください")).toBeTruthy();

    fireEvent.change(screen.getByLabelText("理由"), { target: { value: "あ".repeat(500) } });
    fireEvent.click(screen.getByRole("button", { name: "差戻し" }));
    expect(onSubmit).toHaveBeenCalledWith(
      { toStatus: "RETURNED", version: 2, reason: "あ".repeat(500) },
      "担当",
    );

    fireEvent.click(screen.getByRole("button", { name: "承認" }));
    expect(onSubmit).toHaveBeenLastCalledWith({ toStatus: "APPROVED", version: 2 }, "担当");
  });

  it("差戻しでは再提出だけ", () => {
    const onSubmit = renderPanel("RETURNED", 3);
    expect(screen.getByRole("button", { name: "再提出" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "審査開始" })).toBeNull();
    expect(screen.queryByRole("button", { name: "承認" })).toBeNull();
    expect(screen.queryByRole("button", { name: "差戻し" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "再提出" }));
    expect(onSubmit).toHaveBeenCalledWith({ toStatus: "RECEIVED", version: 3 }, "担当");
  });

  it("承認ではボタンを出さない", () => {
    renderPanel("APPROVED");
    expect(screen.getByText("この申請はこれ以上状態を変えられません。")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "審査開始" })).toBeNull();
    expect(screen.queryByRole("button", { name: "承認" })).toBeNull();
    expect(screen.queryByRole("button", { name: "差戻し" })).toBeNull();
    expect(screen.queryByRole("button", { name: "再提出" })).toBeNull();
  });

  it("操作する人が空白だけなら送らない", () => {
    const onSubmit = vi.fn();
    render(
      <OperatorProvider>
        <StatusChangePanel
          status="RECEIVED"
          version={1}
          pending={false}
          serverReasonError={null}
          onSubmit={onSubmit}
        />
      </OperatorProvider>,
    );
    fireEvent.change(screen.getByLabelText("操作する人"), { target: { value: "　" } });
    fireEvent.click(screen.getByRole("button", { name: "審査開始" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("操作する人を入力してください")).toBeTruthy();
  });

  it("サーバーが返した理由の message を理由欄の近くに出す", () => {
    renderPanel("IN_REVIEW", 1, "サーバーが拒否しました");
    expect(document.getElementById("return-reason-error")?.textContent).toBe("サーバーが拒否しました");
  });
});

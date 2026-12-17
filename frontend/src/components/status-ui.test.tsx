import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApplicationStatus } from "@/api/applications";
import { StatusChangePanel } from "@/components/status-change-panel";
import { StatusText } from "@/components/status-text";
import { STATUS_LABEL } from "@/domain/status";

const bothRoles = ["applicant", "approver"];

function renderPanel(
  status: ApplicationStatus,
  version = 4,
  serverReasonError: string | null = null,
  roles: readonly string[] = bothRoles,
) {
  const onSubmit = vi.fn();
  render(
    <StatusChangePanel
      status={status}
      roles={roles}
      version={version}
      pending={false}
      serverReasonError={serverReasonError}
      onSubmit={onSubmit}
    />,
  );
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
    expect(screen.queryByLabelText("操作する人")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "審査開始" }));
    expect(onSubmit).toHaveBeenCalledWith({ toStatus: "IN_REVIEW", version: 4 });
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
    expect(onSubmit).toHaveBeenCalledWith({ toStatus: "RETURNED", version: 2, reason: "あ".repeat(500) });

    fireEvent.click(screen.getByRole("button", { name: "承認" }));
    expect(onSubmit).toHaveBeenLastCalledWith({ toStatus: "APPROVED", version: 2 });
  });

  it("差戻しでは再提出だけ", () => {
    const onSubmit = renderPanel("RETURNED", 3);
    expect(screen.getByRole("button", { name: "再提出" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "審査開始" })).toBeNull();
    expect(screen.queryByRole("button", { name: "承認" })).toBeNull();
    expect(screen.queryByRole("button", { name: "差戻し" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "再提出" }));
    expect(onSubmit).toHaveBeenCalledWith({ toStatus: "RECEIVED", version: 3 });
  });

  it("承認ではボタンを出さない", () => {
    renderPanel("APPROVED");
    expect(screen.getByText("この申請はこれ以上状態を変えられません。")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "審査開始" })).toBeNull();
    expect(screen.queryByRole("button", { name: "承認" })).toBeNull();
    expect(screen.queryByRole("button", { name: "差戻し" })).toBeNull();
    expect(screen.queryByRole("button", { name: "再提出" })).toBeNull();
  });

  it("サーバーが返した理由の message を理由欄の近くに出す", () => {
    renderPanel("IN_REVIEW", 1, "サーバーが拒否しました");
    expect(document.getElementById("return-reason-error")?.textContent).toBe("サーバーが拒否しました");
  });
});

const BUTTONS = ["審査開始", "承認", "差戻し", "再提出"] as const;
const FINISHED = "この申請はこれ以上状態を変えられません。";

/** 契約の権限表と actionsFor の両方を満たすボタン。期待値は表で固定する。 */
const roleStatusButtons: {
  name: string;
  roles: string[];
  status: ApplicationStatus;
  buttons: string[];
}[] = [
  { name: "ロールなし", roles: [], status: "RECEIVED", buttons: [] },
  { name: "ロールなし", roles: [], status: "IN_REVIEW", buttons: [] },
  { name: "ロールなし", roles: [], status: "RETURNED", buttons: [] },
  { name: "ロールなし", roles: [], status: "APPROVED", buttons: [] },
  { name: "applicant", roles: ["applicant"], status: "RECEIVED", buttons: [] },
  { name: "applicant", roles: ["applicant"], status: "IN_REVIEW", buttons: [] },
  { name: "applicant", roles: ["applicant"], status: "RETURNED", buttons: ["再提出"] },
  { name: "applicant", roles: ["applicant"], status: "APPROVED", buttons: [] },
  { name: "approver", roles: ["approver"], status: "RECEIVED", buttons: ["審査開始"] },
  { name: "approver", roles: ["approver"], status: "IN_REVIEW", buttons: ["承認", "差戻し"] },
  { name: "approver", roles: ["approver"], status: "RETURNED", buttons: [] },
  { name: "approver", roles: ["approver"], status: "APPROVED", buttons: [] },
  { name: "両方", roles: ["approver", "applicant"], status: "RECEIVED", buttons: ["審査開始"] },
  { name: "両方", roles: ["approver", "applicant"], status: "IN_REVIEW", buttons: ["承認", "差戻し"] },
  { name: "両方", roles: ["approver", "applicant"], status: "RETURNED", buttons: ["再提出"] },
  { name: "両方", roles: ["approver", "applicant"], status: "APPROVED", buttons: [] },
  { name: "未知のロール", roles: ["administrator"], status: "RECEIVED", buttons: [] },
  { name: "未知のロール", roles: ["administrator"], status: "IN_REVIEW", buttons: [] },
  { name: "未知のロール", roles: ["administrator"], status: "RETURNED", buttons: [] },
  { name: "未知のロール", roles: ["administrator"], status: "APPROVED", buttons: [] },
];

describe("ロールと状態の全組み合わせで出るボタン", () => {
  it.each(roleStatusButtons)("$name × $status", ({ roles, status, buttons }) => {
    renderPanel(status, 1, null, roles);
    for (const label of BUTTONS) {
      const button = screen.queryByRole("button", { name: label });
      if (buttons.includes(label)) {
        expect(button).toBeTruthy();
      } else {
        expect(button).toBeNull();
      }
    }
    if (status === "APPROVED") {
      expect(screen.getByText(FINISHED)).toBeTruthy();
    } else {
      expect(screen.queryByText(FINISHED)).toBeNull();
    }
    if (buttons.includes("差戻し")) {
      expect(screen.getByLabelText("理由")).toBeTruthy();
    } else {
      expect(screen.queryByLabelText("理由")).toBeNull();
    }
  });
});

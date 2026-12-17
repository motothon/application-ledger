import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { OperatorProvider } from "@/components/operator";

import { CreateForm } from "./create-form";

const { push, createApplication } = vi.hoisted(() => ({
  push: vi.fn(),
  createApplication: vi.fn(),
}));

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push }),
}));

vi.mock("@/api/applications", () => ({
  createApplication,
}));

function renderForm() {
  render(
    <OperatorProvider>
      <CreateForm />
    </OperatorProvider>,
  );
}

function fillValid() {
  fireEvent.change(screen.getByLabelText("操作する人"), { target: { value: "検証担当" } });
  fireEvent.change(screen.getByLabelText("申請者"), { target: { value: "山田" } });
  fireEvent.change(screen.getByLabelText("件名"), { target: { value: "件名" } });
  fireEvent.change(screen.getByLabelText("本文"), { target: { value: "本文" } });
}

describe("登録フォーム", () => {
  beforeEach(() => {
    push.mockReset();
    createApplication.mockReset();
  });

  it("空や空白だけは欄ごとに理由を出して送らない", () => {
    renderForm();
    fireEvent.change(screen.getByLabelText("操作する人"), { target: { value: "検証担当" } });
    fireEvent.change(screen.getByLabelText("申請者"), { target: { value: "" } });
    fireEvent.change(screen.getByLabelText("件名"), { target: { value: "   " } });
    fireEvent.change(screen.getByLabelText("本文"), { target: { value: "　" } });
    fireEvent.click(screen.getByRole("button", { name: "登録" }));
    expect(createApplication).not.toHaveBeenCalled();
    expect(document.getElementById("applicantName-error")?.textContent).toContain("入力");
    expect(document.getElementById("title-error")?.textContent).toContain("空白");
    expect(document.getElementById("body-error")?.textContent).toContain("空白");
  });

  it("上限ちょうどは送り、詳細へ移る", async () => {
    createApplication.mockResolvedValue({ ok: true, data: { id: 7 } });
    renderForm();
    fireEvent.change(screen.getByLabelText("操作する人"), { target: { value: "検証担当" } });
    fireEvent.change(screen.getByLabelText("申請者"), { target: { value: "あ".repeat(100) } });
    fireEvent.change(screen.getByLabelText("件名"), { target: { value: "あ".repeat(200) } });
    fireEvent.change(screen.getByLabelText("本文"), { target: { value: "あ".repeat(4000) } });
    fireEvent.click(screen.getByRole("button", { name: "登録" }));
    await waitFor(() => expect(push).toHaveBeenCalledWith("/applications/7"));
    expect(createApplication).toHaveBeenCalledWith({
      operatorName: "検証担当",
      body: {
        applicantName: "あ".repeat(100),
        title: "あ".repeat(200),
        body: "あ".repeat(4000),
      },
    });
  });

  it("上限+1は送らない", () => {
    renderForm();
    fillValid();
    fireEvent.change(screen.getByLabelText("件名"), { target: { value: "あ".repeat(201) } });
    fireEvent.click(screen.getByRole("button", { name: "登録" }));
    expect(createApplication).not.toHaveBeenCalled();
    expect(document.getElementById("title-error")?.textContent).toContain("200文字以内");
  });

  it("backend の 400 は該当欄の近くに message を出す", async () => {
    createApplication.mockResolvedValue({
      ok: false,
      failure: {
        kind: "invalid",
        detail: "入力内容を確認してください",
        fields: [{ field: "title", message: "サーバーが拒否しました" }],
      },
    });
    renderForm();
    fillValid();
    fireEvent.click(screen.getByRole("button", { name: "登録" }));
    await waitFor(() => {
      expect(document.getElementById("title-error")?.textContent).toBe("サーバーが拒否しました");
    });
    expect(push).not.toHaveBeenCalled();
  });
});

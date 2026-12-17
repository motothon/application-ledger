import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApplicationDetail } from "@/api/applications";

import { DetailView } from "./detail-view";

const getApplication = vi.fn();
const changeApplicationStatus = vi.fn();

vi.mock("@/api/applications", () => ({
  getApplication: (...args: unknown[]) => getApplication(...args),
  changeApplicationStatus: (...args: unknown[]) => changeApplicationStatus(...args),
}));

const application: ApplicationDetail = {
  id: 1,
  applicationNo: "A-000001",
  applicantName: "申請者",
  title: "件名",
  body: "本文",
  status: "RECEIVED",
  version: 0,
  createdAt: "2026-04-01T00:00:00Z",
  updatedAt: "2026-04-01T00:00:00Z",
  history: [],
};

beforeEach(() => {
  getApplication.mockReset();
  changeApplicationStatus.mockReset();
});

describe("詳細画面の権限エラー", () => {
  it("状態変更が 403 なら「権限がありません」を出し、読み直しは勧めない", async () => {
    getApplication.mockResolvedValue({ ok: true, data: application });
    changeApplicationStatus.mockResolvedValue({ ok: false, failure: { kind: "forbidden" } });
    render(<DetailView id="1" />);
    fireEvent.click(await screen.findByRole("button", { name: "審査開始" }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("権限がありません");
    expect(screen.queryByRole("button", { name: "最新の内容を読み直す" })).toBeNull();
    expect(screen.queryByRole("button", { name: "もう一度読み込む" })).toBeNull();
    expect(screen.getByTestId("application-no").textContent).toBe("A-000001");
  });

  it("詳細の取得が 403 なら「権限がありません」だけを出す", async () => {
    getApplication.mockResolvedValue({ ok: false, failure: { kind: "forbidden" } });
    render(<DetailView id="1" />);
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("権限がありません"));
    expect(screen.queryByTestId("application-no")).toBeNull();
  });
});

import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { NewApplicationBody } from "./new-application-body";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

describe("登録画面", () => {
  it("applicant はフォームを出す", () => {
    render(<NewApplicationBody roles={["applicant"]} />);
    expect(screen.getByLabelText("申請者")).toBeTruthy();
    expect(screen.getByLabelText("件名")).toBeTruthy();
    expect(screen.getByLabelText("本文")).toBeTruthy();
    expect(screen.getByRole("button", { name: "登録" })).toBeTruthy();
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("applicant でない人には権限がありませんを出し、フォームを出さない", () => {
    const approver = render(<NewApplicationBody roles={["approver"]} />);
    expect(screen.getByRole("alert").textContent).toContain("権限がありません");
    expect(screen.queryByLabelText("申請者")).toBeNull();
    expect(screen.queryByRole("button", { name: "登録" })).toBeNull();
    approver.unmount();

    render(<NewApplicationBody roles={[]} />);
    expect(screen.getByRole("alert").textContent).toContain("権限がありません");
    expect(screen.queryByLabelText("件名")).toBeNull();
    expect(screen.queryByLabelText("本文")).toBeNull();
  });
});

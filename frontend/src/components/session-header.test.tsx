import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { SessionHeader } from "./session-header";

describe("ログイン中の表示", () => {
  it("名前を出し、操作する人の入力欄は出さない", () => {
    render(<SessionHeader name="申請 一郎" />);
    expect(screen.getByTestId("signed-in-name").textContent).toBe("申請 一郎");
    expect(screen.getByRole("button", { name: "ログアウト" })).toBeTruthy();
    expect(screen.queryByLabelText("操作する人")).toBeNull();
  });
});

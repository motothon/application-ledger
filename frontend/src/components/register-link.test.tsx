import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { RegisterLink } from "./register-link";

describe("登録画面へのリンク", () => {
  it("applicant のときだけ出す", () => {
    const applicant = render(<RegisterLink roles={["applicant"]} />);
    expect(screen.getByRole("link", { name: "申請を登録する" }).getAttribute("href")).toBe("/applications/new");
    applicant.unmount();

    render(<RegisterLink roles={["approver"]} />);
    expect(screen.queryByRole("link", { name: "申請を登録する" })).toBeNull();

    render(<RegisterLink roles={[]} />);
    expect(screen.queryByRole("link", { name: "申請を登録する" })).toBeNull();
  });
});

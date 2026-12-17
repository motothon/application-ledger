import { expect, openApprover, registerApplication, test } from "./support";

test("受付から審査、差戻し、再提出を経て承認できる", async ({ page, browser }) => {
  await registerApplication(page, {
    applicantName: "承認まで",
    title: "状態遷移",
    body: "本文です",
  });
  const url = page.url();
  const approver = await openApprover(browser);
  await approver.page.goto(url);

  await expect(approver.page.getByRole("button", { name: "審査開始" })).toBeVisible();
  await expect(approver.page.getByRole("button", { name: "承認" })).toHaveCount(0);
  await expect(approver.page.getByRole("button", { name: "差戻し" })).toHaveCount(0);
  await expect(approver.page.getByRole("button", { name: "再提出" })).toHaveCount(0);

  await approver.page.getByRole("button", { name: "審査開始" }).click();
  await expect(approver.page.locator("#current-status")).toHaveText("審査中");
  await approver.page.getByLabel("理由").fill("書類不足");
  await approver.page.getByRole("button", { name: "差戻し" }).click();
  await expect(approver.page.locator("#current-status")).toHaveText("差戻し");
  await expect(approver.page.getByTestId("history").locator("tbody tr").nth(2).locator("td").nth(3)).toHaveText(
    "書類不足",
  );

  await page.reload();
  await page.getByRole("button", { name: "再提出" }).click();
  await expect(page.locator("#current-status")).toHaveText("受付");
  await expect(page.getByText("本文です")).toBeVisible();

  await approver.page.reload();
  await approver.page.getByRole("button", { name: "審査開始" }).click();
  await expect(approver.page.locator("#current-status")).toHaveText("審査中");
  await approver.page.getByRole("button", { name: "承認" }).click();
  await expect(approver.page.locator("#current-status")).toHaveText("承認");
  await expect(approver.page.getByRole("button", { name: "審査開始" })).toHaveCount(0);
  await expect(approver.page.getByRole("button", { name: "承認" })).toHaveCount(0);
  await expect(approver.page.getByRole("button", { name: "差戻し" })).toHaveCount(0);
  await expect(approver.page.getByRole("button", { name: "再提出" })).toHaveCount(0);
  await expect(approver.page.getByText("この申請はこれ以上状態を変えられません。")).toBeVisible();

  await expect(approver.page.getByTestId("history").locator("tbody tr td:nth-child(2)")).toHaveText([
    "受付",
    "審査中",
    "差戻し",
    "受付",
    "審査中",
    "承認",
  ]);
  await approver.close();
});

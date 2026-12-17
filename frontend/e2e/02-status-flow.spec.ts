import { expect, registerApplication, test } from "./support";

test("受付から審査、差戻し、再提出を経て承認できる", async ({ page }) => {
  await registerApplication(page, {
    applicantName: "承認まで",
    title: "状態遷移",
    body: "本文です",
  });

  await expect(page.getByRole("button", { name: "審査開始" })).toBeVisible();
  await expect(page.getByRole("button", { name: "承認" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "差戻し" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "再提出" })).toHaveCount(0);

  await page.getByRole("button", { name: "審査開始" }).click();
  await expect(page.locator("#current-status")).toHaveText("審査中");
  await page.getByLabel("理由").fill("書類不足");
  await page.getByRole("button", { name: "差戻し" }).click();
  await expect(page.locator("#current-status")).toHaveText("差戻し");
  await expect(page.getByTestId("history").locator("tbody tr").nth(2).locator("td").nth(3)).toHaveText(
    "書類不足",
  );

  await page.getByRole("button", { name: "再提出" }).click();
  await expect(page.locator("#current-status")).toHaveText("受付");
  await expect(page.getByText("本文です")).toBeVisible();
  await page.getByRole("button", { name: "審査開始" }).click();
  await expect(page.locator("#current-status")).toHaveText("審査中");
  await page.getByRole("button", { name: "承認" }).click();
  await expect(page.locator("#current-status")).toHaveText("承認");
  await expect(page.getByRole("button", { name: "審査開始" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "承認" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "差戻し" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "再提出" })).toHaveCount(0);
  await expect(page.getByText("この申請はこれ以上状態を変えられません。")).toBeVisible();

  await expect(page.getByTestId("history").locator("tbody tr td:nth-child(2)")).toHaveText([
    "受付",
    "審査中",
    "差戻し",
    "受付",
    "審査中",
    "承認",
  ]);
});

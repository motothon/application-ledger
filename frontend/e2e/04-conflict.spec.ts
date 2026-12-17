import { expect, registerApplication, test } from "./support";

test("先に更新された申請は 409 と読み直す手段を出す", async ({ page, context }) => {
  await registerApplication(page, {
    applicantName: "同時更新",
    title: "版が古い",
    body: "本文です",
  });
  const url = page.url();
  const other = await context.newPage();
  await other.goto(url);
  await other.getByLabel("操作する人").fill("別の人");
  await expect(other.locator("#current-status")).toHaveText("受付");

  await page.getByRole("button", { name: "審査開始" }).click();
  await expect(page.locator("#current-status")).toHaveText("審査中");

  await other.getByRole("button", { name: "審査開始" }).click();
  await expect(
    other.getByRole("alert").filter({ hasText: "ほかの更新と重なったか、できない状態変更" }),
  ).toBeVisible();
  await expect(other.getByRole("button", { name: "最新の内容を読み直す" })).toBeVisible();
  await expect(other.locator("#current-status")).toHaveText("受付");

  await other.getByRole("button", { name: "最新の内容を読み直す" }).click();
  await expect(other.locator("#current-status")).toHaveText("審査中");
  await expect(other.getByRole("button", { name: "審査開始" })).toHaveCount(0);
  await expect(other.getByRole("button", { name: "承認" })).toBeVisible();
});

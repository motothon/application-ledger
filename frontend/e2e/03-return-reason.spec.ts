import { expect, registerApplication, test } from "./support";

test("理由がない差戻しは送らず、審査中のまま止まる", async ({ page }) => {
  await registerApplication(page, {
    applicantName: "差戻し確認",
    title: "理由必須",
    body: "本文です",
  });
  await page.getByRole("button", { name: "審査開始" }).click();
  await expect(page.locator("#current-status")).toHaveText("審査中");

  let statusPosts = 0;
  page.on("request", (request) => {
    if (request.method() === "POST" && request.url().includes("/status-changes")) {
      statusPosts += 1;
    }
  });

  await page.getByRole("button", { name: "差戻し" }).click();
  await expect(page.getByText("理由を入力してください")).toBeVisible();
  await expect(page.locator("#current-status")).toHaveText("審査中");
  expect(statusPosts).toBe(0);

  await page.getByLabel("理由").fill("   ");
  await page.getByRole("button", { name: "差戻し" }).click();
  await expect(page.getByText("空白のみにはできません")).toBeVisible();
  await expect(page.locator("#current-status")).toHaveText("審査中");
  expect(statusPosts).toBe(0);

  await page.getByLabel("理由").fill("　");
  await page.getByRole("button", { name: "差戻し" }).click();
  await expect(page.getByText("空白のみにはできません")).toBeVisible();
  expect(statusPosts).toBe(0);
});

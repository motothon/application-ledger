import { expect, openApprover, registerApplication, test } from "./support";

test("理由がない差戻しは送らず、審査中のまま止まる", async ({ page, browser }) => {
  await registerApplication(page, {
    applicantName: "差戻し確認",
    title: "理由必須",
    body: "本文です",
  });
  const approver = await openApprover(browser);
  await approver.page.goto(page.url());
  await approver.page.getByRole("button", { name: "審査開始" }).click();
  await expect(approver.page.locator("#current-status")).toHaveText("審査中");

  let statusPosts = 0;
  approver.page.on("request", (request) => {
    if (request.method() === "POST" && request.url().includes("/status-changes")) {
      statusPosts += 1;
    }
  });

  await approver.page.getByRole("button", { name: "差戻し" }).click();
  await expect(approver.page.getByText("理由を入力してください")).toBeVisible();
  await expect(approver.page.locator("#current-status")).toHaveText("審査中");
  expect(statusPosts).toBe(0);

  await approver.page.getByLabel("理由").fill("   ");
  await approver.page.getByRole("button", { name: "差戻し" }).click();
  await expect(approver.page.getByText("空白のみにはできません")).toBeVisible();
  await expect(approver.page.locator("#current-status")).toHaveText("審査中");
  expect(statusPosts).toBe(0);

  await approver.page.getByLabel("理由").fill("　");
  await approver.page.getByRole("button", { name: "差戻し" }).click();
  await expect(approver.page.getByText("空白のみにはできません")).toBeVisible();
  expect(statusPosts).toBe(0);
  await approver.close();
});

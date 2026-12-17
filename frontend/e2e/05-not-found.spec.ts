import { expect, test } from "./support";

test("ない申請は見つからないと分かる", async ({ page }) => {
  await page.goto("/applications/999999999");
  await expect(page.getByRole("alert").filter({ hasText: "見つかりません" })).toBeVisible();
  await page.goto("/applications/not-an-id");
  await expect(page.getByRole("alert").filter({ hasText: "見つかりません" })).toBeVisible();
});

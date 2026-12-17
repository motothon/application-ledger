import { expect, test } from "./support";

const password = "dev-only-dummy";

test("未ログインは Keycloak へ行き、戻ったあとログアウトできる", async ({ page }) => {
  await page.goto("/");
  await expect(page).toHaveURL(/\/realms\/application-ledger/);
  await page.locator("#username").fill("applicant1");
  await page.locator("#password").fill(password);
  await page.locator("#kc-login").click();
  await expect(page.getByRole("heading", { name: "申請受付台帳" })).toBeVisible();
  await expect(page.getByTestId("signed-in-name")).toHaveText("申請 一郎");
  await expect(page.getByLabel("操作する人")).toHaveCount(0);

  const session = (await page.context().cookies()).find((cookie) => cookie.name === "ledger_session");
  expect(session?.httpOnly).toBe(true);
  expect(session?.sameSite).toBe("Lax");
  expect(session?.secure).toBe(false);
  const html = await page.content();
  expect(html).not.toContain(session?.value ?? "missing-session");
  expect(html).not.toContain("eyJ");
  const visibleCookie = await page.evaluate(() => document.cookie);
  expect(visibleCookie).not.toContain("ledger_session");
  expect(await page.evaluate(() => localStorage.getItem("application-ledger.operatorName"))).toBeNull();

  const logoutResponsePromise = page.waitForResponse(
    (response) => response.request().method() === "POST" && response.url().includes("/logout"),
  );
  await page.getByRole("button", { name: "ログアウト" }).click();
  const logoutResponse = await logoutResponsePromise;
  expect(logoutResponse.status()).toBe(303);
  await page.locator("#kc-logout").click();
  await expect(page).toHaveURL(/\/realms\/application-ledger/);
  await expect(page.locator("#username")).toBeVisible();
  await expect(page.getByRole("heading", { name: "申請受付台帳" })).toHaveCount(0);
});

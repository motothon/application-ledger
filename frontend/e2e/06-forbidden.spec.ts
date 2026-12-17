import { expect, registerApplication, test } from "./support";

test("applicant1 が審査開始を API に送ると 403 になり、申請は変わらない", async ({ page, baseURL }) => {
  await registerApplication(page, {
    applicantName: "権限確認",
    title: "applicant は審査開始できない",
    body: "本文です",
  });
  const id = page.url().match(/\/applications\/(\d+)$/)?.[1];
  expect(id).toBeDefined();
  const origin = new URL(baseURL ?? "http://localhost:5678").origin;

  const response = await page.request.post(`/bff/applications/${id}/status-changes`, {
    headers: { origin },
    data: { toStatus: "IN_REVIEW", version: 0 },
  });
  expect(response.status()).toBe(403);
  expect(response.headers()["content-type"]).toContain("application/problem+json");
  const text = await response.text();
  expect(JSON.parse(text)).toMatchObject({ status: 403, title: "Forbidden" });
  expect(text).not.toContain("Exception");
  expect(text).not.toContain("eyJ");

  const detail = await page.request.get(`/bff/applications/${id}`);
  expect(detail.status()).toBe(200);
  expect((await detail.json()).status).toBe("RECEIVED");
});

test("画面から審査開始を押すと「権限がありません」と出て、状態は変わらない", async ({ page }) => {
  await registerApplication(page, {
    applicantName: "権限確認",
    title: "画面でも止まる",
    body: "本文です",
  });
  await page.getByRole("button", { name: "審査開始" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "権限がありません" })).toBeVisible();
  await expect(page.locator("#current-status")).toHaveText("受付");
  await expect(page.getByTestId("history").locator("tbody tr")).toHaveCount(1);
});

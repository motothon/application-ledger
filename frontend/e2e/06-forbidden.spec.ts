import { expect, noroleStorage, openApprover, registerApplication, test } from "./support";

test("applicant1 の一覧には登録リンクがある", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("link", { name: "申請を登録する" })).toBeVisible();
});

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

test("applicant1 の詳細に審査開始のボタンがない", async ({ page }) => {
  await registerApplication(page, {
    applicantName: "権限確認",
    title: "審査開始は出ない",
    body: "本文です",
  });
  await expect(page.locator("#current-status")).toHaveText("受付");
  await expect(page.getByRole("button", { name: "審査開始" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "承認" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "差戻し" })).toHaveCount(0);
  await expect(page.getByText("この申請はこれ以上状態を変えられません。")).toHaveCount(0);
  await expect(page.getByTestId("history").locator("tbody tr")).toHaveCount(1);
});

test("approver1 に登録リンクがなく、登録画面を直接開くとフォームがない", async ({ browser }) => {
  const approver = await openApprover(browser);
  await approver.page.goto("/");
  await expect(approver.page.getByTestId("signed-in-name")).toHaveText("承認 花子");
  await expect(approver.page.getByRole("link", { name: "申請を登録する" })).toHaveCount(0);

  await approver.page.goto("/applications/new");
  await expect(approver.page.getByRole("heading", { name: "申請を登録する" })).toBeVisible();
  await expect(approver.page.getByRole("alert").filter({ hasText: "権限がありません" })).toBeVisible();
  await expect(approver.page.getByLabel("申請者")).toHaveCount(0);
  await expect(approver.page.getByLabel("件名")).toHaveCount(0);
  await expect(approver.page.getByLabel("本文")).toHaveCount(0);
  await expect(approver.page.getByRole("button", { name: "登録" })).toHaveCount(0);
  await approver.close();
});

test("norole1 が一覧を開くと権限がありません", async ({ browser }) => {
  const context = await browser.newContext({ storageState: noroleStorage });
  const page = await context.newPage();
  try {
    await page.goto("/");
    await expect(page.getByTestId("signed-in-name")).toHaveText("権限 なし");
    await expect(page.getByRole("alert").filter({ hasText: "権限がありません" })).toBeVisible();
    await expect(page.getByRole("link", { name: "申請を登録する" })).toHaveCount(0);
  } finally {
    await context.close();
  }
});

import { expect, registerApplication, test } from "./support";

test("0件から登録し、一覧と詳細とページを行き来できる", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "申請受付台帳" })).toBeVisible();
  await expect(page.getByText("0件です。申請はありません。")).toBeVisible();

  await registerApplication(page, {
    applicantName: "山田太郎",
    title: "件名A",
    body: "本文Aです",
  });
  await expect(page.locator("#current-status")).toHaveText("受付");
  await expect(page.getByText("本文Aです")).toBeVisible();
  await expect(page.getByTestId("application-no")).toHaveText(/^A-\d{6,}$/);
  const history = page.getByTestId("history").locator("tbody tr");
  await expect(history).toHaveCount(1);
  await expect(history.locator("td").nth(0)).toHaveText("なし");
  await expect(history.locator("td").nth(1)).toHaveText("受付");
  await expect(history.locator("td").nth(2)).toHaveText("申請 一郎");

  await page.goto("/");
  await expect(page.getByRole("link", { name: "件名A" })).toBeVisible();
  await expect(page.getByRole("cell", { name: "受付" })).toBeVisible();

  await registerApplication(page, {
    applicantName: "佐藤花子",
    title: "件名B",
    body: "本文Bです",
  });

  await page.goto("/?size=1");
  await expect(page.getByRole("link", { name: "件名B" })).toBeVisible();
  await expect(page.getByRole("link", { name: "件名A" })).toHaveCount(0);
  await page.getByRole("button", { name: "次のページ" }).click();
  await expect(page).toHaveURL(/page=1/);
  await expect(page).toHaveURL(/size=1/);
  await expect(page.getByRole("link", { name: "件名A" })).toBeVisible();
  await page.reload();
  await expect(page.getByRole("link", { name: "件名A" })).toBeVisible();
  await expect(page.getByLabel("状態")).toHaveValue("");

  await page.getByRole("button", { name: "前のページ" }).click();
  await expect(page.getByRole("link", { name: "件名B" })).toBeVisible();
  await page.getByLabel("状態").selectOption("RECEIVED");
  await expect(page).toHaveURL(/status=RECEIVED/);
  await expect(page).toHaveURL(/page=0/);
  await expect(page.getByRole("link", { name: "件名B" })).toBeVisible();
  await page.reload();
  await expect(page.getByLabel("状態")).toHaveValue("RECEIVED");
  await expect(page.getByRole("link", { name: "件名B" })).toBeVisible();
});

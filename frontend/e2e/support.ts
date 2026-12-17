import path from "node:path";

import { test as base, expect, type Browser, type Page } from "@playwright/test";

export const test = base;
export { expect };

export const approverStorage = path.join(process.cwd(), "e2e/.auth/approver1.json");
export const noroleStorage = path.join(process.cwd(), "e2e/.auth/norole1.json");

export async function registerApplication(
  page: Page,
  input: { applicantName: string; title: string; body: string },
) {
  await page.goto("/applications/new");
  await page.getByLabel("申請者").fill(input.applicantName);
  await page.getByLabel("件名").fill(input.title);
  await page.getByLabel("本文").fill(input.body);
  await page.getByRole("button", { name: "登録" }).click();
  await page.waitForURL(/\/applications\/\d+$/);
}

export async function openApprover(browser: Browser): Promise<{ page: Page; close: () => Promise<void> }> {
  const context = await browser.newContext({ storageState: approverStorage });
  const page = await context.newPage();
  return { page, close: () => context.close() };
}

import { test as base, expect, type Page } from "@playwright/test";

const apiBaseUrl = process.env.API_BASE_URL ?? "http://127.0.0.1:5671";

declare global {
  interface Window {
    __APPLICATION_LEDGER_API_BASE_URL__?: string;
  }
}

export const test = base.extend({
  context: async ({ context }, ready) => {
    await context.addInitScript((url) => {
      window.__APPLICATION_LEDGER_API_BASE_URL__ = url;
    }, apiBaseUrl);
    await ready(context);
  },
});

export { expect };

export async function registerApplication(
  page: Page,
  input: { applicantName: string; title: string; body: string },
) {
  await page.goto("/applications/new");
  await page.getByLabel("操作する人").fill("検証担当");
  await page.getByLabel("申請者").fill(input.applicantName);
  await page.getByLabel("件名").fill(input.title);
  await page.getByLabel("本文").fill(input.body);
  await page.getByRole("button", { name: "登録" }).click();
  await page.waitForURL(/\/applications\/\d+$/);
}

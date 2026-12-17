import { execFileSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import path from "node:path";

import { chromium, type Page } from "@playwright/test";

const authDir = path.join(process.cwd(), "e2e/.auth");
const password = "dev-only-dummy";

/**
 * 台帳を空にするのは E2E_RESET_DB=1 のときだけ。
 * PGHOST などは psql の標準の環境変数なので、そろっていてもこれだけでは消さない。
 * 検証スキルは先行チェックで行が入るため、57-ui.sh がこの変数を立ててから Playwright を起動する。
 * CI のデータベースはジョブの開始時に空なので、この変数は立てない。
 */
export default async function globalSetup(): Promise<void> {
  if (process.env.E2E_RESET_DB === "1") {
    resetDatabase();
  }
  mkdirSync(authDir, { recursive: true });
  await saveStorage("applicant1", path.join(authDir, "applicant1.json"));
  await saveStorage("approver1", path.join(authDir, "approver1.json"));
  await saveStorage("norole1", path.join(authDir, "norole1.json"));
}

function resetDatabase(): void {
  const host = process.env.PGHOST;
  const port = process.env.PGPORT;
  const user = process.env.PGUSER;
  const database = process.env.PGDATABASE;
  if (!host || !port || !user || !database) {
    throw new Error("E2E_RESET_DB=1 ですが、接続先（PGHOST, PGPORT, PGUSER, PGDATABASE）が足りません");
  }
  execFileSync(
    "psql",
    [
      "-h",
      host,
      "-p",
      port,
      "-U",
      user,
      "-d",
      database,
      "-v",
      "ON_ERROR_STOP=1",
      "-c",
      "TRUNCATE status_histories, applications RESTART IDENTITY; ALTER SEQUENCE application_no_seq RESTART WITH 1;",
    ],
    { env: process.env, stdio: "inherit" },
  );
}

async function saveStorage(username: string, file: string): Promise<void> {
  const baseURL = process.env.FRONTEND_BASE_URL ?? "http://localhost:5678";
  const browser = await chromium.launch();
  const page = await browser.newPage();
  try {
    await signIn(page, baseURL, username);
    await page.context().storageState({ path: file });
  } finally {
    await browser.close();
  }
}

async function signIn(page: Page, baseURL: string, username: string): Promise<void> {
  await page.goto(baseURL);
  await page.locator("#username").fill(username);
  await page.locator("#password").fill(password);
  await page.locator("#kc-login").click();
  await page.waitForURL((url) => url.origin === new URL(baseURL).origin);
  await page.getByTestId("signed-in-name").waitFor();
}

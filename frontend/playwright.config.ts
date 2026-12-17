import path from "node:path";

import { defineConfig } from "@playwright/test";

const applicantStorage = path.join(process.cwd(), "e2e/.auth/applicant1.json");

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: 0,
  timeout: 60_000,
  expect: { timeout: 15_000 },
  reporter: "list",
  globalSetup: "./e2e/global-setup.ts",
  use: {
    baseURL: process.env.FRONTEND_BASE_URL ?? "http://localhost:5678",
    trace: "retain-on-failure",
  },
  projects: [
    {
      name: "guest",
      testMatch: /00-login\.spec\.ts/,
      use: { browserName: "chromium", storageState: { cookies: [], origins: [] } },
    },
    {
      name: "applicant",
      testIgnore: /00-login\.spec\.ts/,
      use: { browserName: "chromium", storageState: applicantStorage },
    },
  ],
});

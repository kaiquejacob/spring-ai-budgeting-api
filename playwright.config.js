import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./e2e",
  testMatch: "**/*.spec.js",
  globalSetup: "./e2e/global-setup.js",
  outputDir: "./build/playwright/test-results",
  reporter: "list",
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 60_000,
  globalTimeout: 10 * 60_000,
  use: {
    browserName: "chromium",
    headless: true,
    trace: "retain-on-failure"
  }
});

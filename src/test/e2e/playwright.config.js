// @ts-check
const path = require("node:path");
const {defineConfig, devices} = require("@playwright/test");

/**
 * Browser tests run against the real Spring Boot pages (templates, CSS and JS) while every /api call is
 * answered by an in-memory mock (see support/test.js), so they never read or change the database.
 *
 * By default they use an app already running on http://localhost:8080 (e.g. started from IntelliJ) or
 * start one with the Maven wrapper. Set E2E_BASE_URL to test another running instance instead.
 */
const baseURL = process.env.E2E_BASE_URL || "http://localhost:8080";
const repositoryRoot = path.resolve(__dirname, "../../..");

module.exports = defineConfig({
    testDir: "./tests",
    timeout: 30_000,
    expect: {timeout: 5_000},
    fullyParallel: true,
    forbidOnly: !!process.env.CI,
    retries: process.env.CI ? 1 : 0,
    reporter: [["list"], ["html", {open: "never"}]],
    use: {
        baseURL,
        // The PWA service worker would answer some requests itself and bypass the API mocks.
        serviceWorkers: "block",
        locale: "en-GB",
        timezoneId: "Europe/Lisbon",
        trace: "retain-on-failure",
        screenshot: "only-on-failure"
    },
    projects: [
        {name: "chromium", use: {...devices["Desktop Chrome"], viewport: {width: 1600, height: 900}}}
    ],
    webServer: process.env.E2E_BASE_URL ? undefined : {
        command: process.platform === "win32" ? "mvnw.cmd -q spring-boot:run" : "./mvnw -q spring-boot:run",
        cwd: repositoryRoot,
        url: `${baseURL}/login`,
        reuseExistingServer: true,
        timeout: 240_000
    }
});

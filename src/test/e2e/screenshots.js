// Takes the README screenshots from a running local instance (H2 profile, seeded demo user).
//
//   1. start the app:        ./mvnw spring-boot:run   (or mvnw.cmd on Windows)
//   2. from src/test/e2e:    npm install && npx playwright install chromium   (first time only)
//   3. from src/test/e2e:    npm run screenshots
//
// Files are written to docs/screenshots/*.png. Set E2E_BASE_URL to use another instance.
const path = require("node:path");
const {chromium} = require("@playwright/test");

const baseURL = process.env.E2E_BASE_URL || "http://localhost:8080";
const outDir = path.resolve(__dirname, "../../../docs/screenshots");
const pages = [
    ["dashboard", "/dashboard"],
    ["expenses", "/expenses"],
    ["categories", "/categories"],
    ["invoice-reader", "/ai/invoice-reader"]
];

(async () => {
    const browser = await chromium.launch();
    const context = await browser.newContext({
        viewport: {width: 1440, height: 900},
        deviceScaleFactor: 1,
        locale: "en-GB",
        timezoneId: "Europe/Lisbon",
        serviceWorkers: "block"
    });
    const page = await context.newPage();

    await page.goto(`${baseURL}/login?lang=en`, {waitUntil: "networkidle"});
    await page.screenshot({path: path.join(outDir, "login.png")});

    await page.fill("#loginEmail", "test@example.com");
    await page.fill("#loginPassword", "TestPassword123!");
    await Promise.all([
        page.waitForURL(url => !url.pathname.startsWith("/login"), {timeout: 15_000}),
        page.click("#loginForm button[type=submit]")
    ]);

    for (const [name, route] of pages) {
        await page.goto(`${baseURL}${route}`, {waitUntil: "networkidle"});
        await page.waitForTimeout(1000); // let charts and tables finish rendering
        await page.screenshot({path: path.join(outDir, `${name}.png`)});
        console.log(`saved docs/screenshots/${name}.png`);
    }

    await browser.close();
})().catch(err => {
    console.error(err);
    process.exit(1);
});

const {test, expect} = require("../support/test");

// Issue #116: after a deploy the installed app showed the new page with the CSS and JS saved from the previous
// release (the service worker answers /css and /js from its cache first). Pages now link them with the app version,
// and the installed app has an Update app button next to the version badge.
//
// These tests block the service worker (see playwright.config.js), so the button finds no registration and goes
// straight to dropping the saved files and reloading.

const RUNTIME_CACHE = "my-wallet-pwa-e2e:runtime";

/** Makes the page believe it runs as the installed app (display-mode: standalone). */
async function runAsInstalledApp(page) {
    await page.addInitScript(() => {
        const original = window.matchMedia.bind(window);
        window.matchMedia = query => query === "(display-mode: standalone)"
            ? {
                matches: true, media: query, onchange: null,
                addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {},
                dispatchEvent() { return false; }
            }
            : original(query);
    });
}

function updateButton(page) {
    return page.locator("[data-pwa-update]");
}

/** Saves a fake CSS file in a runtime cache and marks the page, so a test can tell whether both survived. */
async function saveFileAndMarkPage(page) {
    await page.evaluate(async cacheName => {
        const cache = await caches.open(cacheName);
        await cache.put("/css/styles.css?v=old", new Response("body {}"));
        window.__beforeUpdate = true;
    }, RUNTIME_CACHE);
}

test("pages link their CSS and JavaScript with the app version", async ({page}) => {
    await page.goto("/expenses");

    const addresses = await page.evaluate(() => [
        ...Array.from(document.querySelectorAll("link[rel=stylesheet]"), link => link.getAttribute("href")),
        ...Array.from(document.querySelectorAll("script[src]"), script => script.getAttribute("src"))
    ].filter(address => address.startsWith("/css/") || address.startsWith("/js/")));

    expect(addresses.length).toBeGreaterThan(0);
    for (const address of addresses) {
        expect(address).toMatch(/\?v=[^&]+$/);
    }
});

test("in a browser tab there is no Update app button", async ({page}) => {
    await page.goto("/expenses");

    await expect(updateButton(page)).toBeHidden();
});

test("in the installed app the Update app button sits next to the version", async ({page}) => {
    await runAsInstalledApp(page);

    await page.goto("/expenses");

    await expect(updateButton(page)).toBeVisible();
    await expect(updateButton(page)).toHaveAccessibleName("Update app");
    await expect(page.locator(".brand-version-row .brand-version")).toBeVisible();
});

test("on a phone the Update app button fits in the top bar", async ({page}) => {
    await runAsInstalledApp(page);
    await page.setViewportSize({width: 360, height: 780});

    await page.goto("/expenses");

    const button = await updateButton(page).boundingBox();
    const menu = await page.locator("[data-sidebar-toggle]").boundingBox();
    expect(button.x + button.width).toBeLessThanOrEqual(menu.x);
    const sidewaysOverflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(sidewaysOverflow).toBeLessThanOrEqual(0);
});

test("Update app drops the saved CSS and JS and reloads the page", async ({page}) => {
    await runAsInstalledApp(page);
    await page.goto("/expenses");
    await saveFileAndMarkPage(page);

    const reloaded = page.waitForEvent("load");

    await updateButton(page).click();

    await reloaded;
    expect(await page.evaluate(() => window.__beforeUpdate)).toBeUndefined();
    expect(await page.evaluate(name => caches.has(name), RUNTIME_CACHE)).toBe(false);
    await expect(updateButton(page)).toBeVisible();
});

test("when the server can't be reached Update app keeps everything and says so", async ({page}) => {
    await runAsInstalledApp(page);
    await page.goto("/expenses");
    await saveFileAndMarkPage(page);
    await page.route("**/sw.js", route => route.abort("internetdisconnected"));
    const message = new Promise(resolve => page.once("dialog", dialog => {
        resolve(dialog.message());
        dialog.accept();
    }));

    await updateButton(page).click();

    expect(await message).toContain("Can't reach the server");
    expect(await page.evaluate(() => window.__beforeUpdate)).toBe(true);
    expect(await page.evaluate(name => caches.has(name), RUNTIME_CACHE)).toBe(true);
    await expect(updateButton(page)).toBeEnabled();
});

const {test, expect} = require("@playwright/test");

// Issue #102: a page opened while the server can't be reached comes from the PWA's offline copy, and that copy
// must be in the app's language. Found on a phone where the Pi became unreachable (the VPN was stopped):
// the app was in English but Expenses opened in Portuguese, from a copy saved while the app was in Portuguese.
//
// These tests let the service worker run (the other browser tests block it) and answer every /api call
// themselves, so they never read or change the database.

test.use({serviceWorkers: "allow"});

test.beforeEach(async ({context}) => {
    await context.addInitScript(() => {
        window.localStorage.setItem("finance.jwt", "e2e-token");
        window.localStorage.setItem("finance.user", JSON.stringify({id: 1, email: "jose@example.com"}));
    });
    await context.route("**/api/**", route => {
        const {pathname} = new URL(route.request().url());
        const body = pathname === "/api/auth/me" ? {id: 1, email: "jose@example.com"} : [];
        return route.fulfill({status: 200, contentType: "application/json", body: JSON.stringify(body)});
    });
});

/** Opens a page and waits until the service worker has saved its offline copies and controls the page. */
async function openWithServiceWorker(page, url) {
    await page.goto(url);
    await page.evaluate(() => navigator.serviceWorker.ready);
    await expect.poll(() => page.evaluate(() => Boolean(navigator.serviceWorker.controller))).toBe(true);
}

/** Makes every page request fail, like a phone that can't reach the server; the /api mock keeps answering. */
async function serverUnreachable(context) {
    await context.route(url => !url.pathname.startsWith("/api/"), route => route.abort("internetdisconnected"));
}

test("a page opened offline is in the app's language, not the language it was last saved in (#102)", async ({context, page}) => {
    await openWithServiceWorker(page, "/dashboard?lang=pt");
    await page.goto("/expenses");
    await expect(page.locator("h1")).toHaveText("Despesas");
    await page.goto("/dashboard?lang=en");
    await serverUnreachable(context);

    await page.goto("/expenses");

    await expect(page.locator("h1")).toHaveText("Expenses");
});

test("a page never opened before is available offline in the app's language (#102)", async ({context, page}) => {
    await openWithServiceWorker(page, "/dashboard?lang=pt");
    await serverUnreachable(context);

    await page.goto("/vendors");

    await expect(page.locator("h1")).toHaveText("Fornecedores");
});

test("the language in the address wins when the page is opened offline (#102)", async ({context, page}) => {
    await openWithServiceWorker(page, "/dashboard?lang=en");
    await serverUnreachable(context);

    await page.goto("/incomes?lang=pt");

    await expect(page.locator("html")).toHaveAttribute("lang", "pt");
});

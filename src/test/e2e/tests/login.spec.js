const {test, expect} = require("../support/test");

test.beforeEach(async ({page}) => {
    // The shared fixture signs the browser in; the login page needs it signed out.
    await page.addInitScript(() => {
        if (window.location.pathname === "/login") {
            window.localStorage.clear();
        }
    });
});

test("too many failed logins say when to try again, in the page's language and from Retry-After (#13)", async ({page}) => {
    await page.route("**/api/auth/login", route => route.fulfill({
        status: 429,
        contentType: "application/json",
        headers: {"Retry-After": "540"},
        body: JSON.stringify({status: 429, error: "Too Many Requests",
            message: "Too many attempts. Try again in 9 minutes.", path: "/api/auth/login"})
    }));
    await page.goto("/login");

    await page.locator("#loginEmail").fill("jose@example.com");
    await page.locator("#loginPassword").fill("WrongPassword123!");
    await page.locator('#loginForm [type="submit"]').click();

    await expect(page.locator("#authStatus")).toHaveText("Too many attempts. Try again in 9 min.");
});

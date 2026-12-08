const {test, expect} = require("../support/test");

// Issue #105: dark mode. The sidebar's Theme choice (System, Light, Dark) is saved on the user's login; System follows
// the phone or PC. The device keeps the last choice so pages draw in the right theme straight away, offline too.

const LIGHT_PAGE_BACKGROUND = "rgb(245, 247, 251)";

function theme(page) {
    return page.locator("html");
}

/** The bodies of the PUT /api/auth/me/theme requests the page sent. */
function themeSaves(api) {
    return api.requestsTo("PUT", "/api/auth/me/theme").map(request => request.body);
}

test("with System, a page follows the phone or PC setting", async ({page}) => {
    await page.emulateMedia({colorScheme: "dark"});

    await page.goto("/expenses");

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
    await expect(page.locator("#appTheme")).toHaveValue("system");
});

test("with System, the page changes when the phone or PC does", async ({page}) => {
    await page.emulateMedia({colorScheme: "light"});
    await page.goto("/expenses");
    await expect(theme(page)).toHaveAttribute("data-theme", "light");

    await page.emulateMedia({colorScheme: "dark"});

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
});

test("the user's own theme wins over the phone or PC setting", async ({api, page}) => {
    api.me.theme = "DARK";
    await page.emulateMedia({colorScheme: "light"});

    await page.goto("/dashboard");

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
    await expect(page.locator("#appTheme")).toHaveValue("dark");
});

test("choosing Dark in the sidebar changes the page and saves it to the user", async ({api, page}) => {
    await page.emulateMedia({colorScheme: "light"});
    await page.goto("/expenses");

    await page.locator("#appTheme").selectOption("dark");

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
    await expect.poll(() => themeSaves(api)).toEqual([{theme: "DARK"}]);
});

test("light mode keeps today's colours and dark mode changes them", async ({page}) => {
    await page.emulateMedia({colorScheme: "light"});
    await page.goto("/expenses");
    const background = () => page.evaluate(() => getComputedStyle(document.body).backgroundColor);
    await expect.poll(background).toBe(LIGHT_PAGE_BACKGROUND);

    await page.locator("#appTheme").selectOption("dark");

    await expect.poll(background).not.toBe(LIGHT_PAGE_BACKGROUND);
});

test("a page draws in the device's last theme before the server answers", async ({page}) => {
    await page.addInitScript(() => window.localStorage.setItem("finance.theme", "dark"));
    await page.route("**/api/auth/me", () => {
        // Never answered: the theme must not wait for the server.
    });
    await page.emulateMedia({colorScheme: "light"});

    await page.goto("/expenses");

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
});

test("a theme chosen offline is saved the next time the app reaches the server", async ({api, page}) => {
    await page.emulateMedia({colorScheme: "light"});
    await page.goto("/expenses");
    await page.route("**/api/auth/me/theme", route => route.abort("internetdisconnected"));
    await page.locator("#appTheme").selectOption("dark");
    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
    await page.unroute("**/api/auth/me/theme");

    await page.reload();

    await expect.poll(() => themeSaves(api)).toEqual([{theme: "DARK"}]);
    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
});

test("the login page uses the device's last theme", async ({page}) => {
    await page.addInitScript(() => {
        window.localStorage.removeItem("finance.jwt");
        window.localStorage.setItem("finance.theme", "dark");
    });
    await page.emulateMedia({colorScheme: "light"});

    await page.goto("/login");

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
});

test("the offline page uses the device's last theme", async ({page}) => {
    await page.addInitScript(() => window.localStorage.setItem("finance.theme", "dark"));
    await page.emulateMedia({colorScheme: "light"});

    await page.goto("/offline.html");

    await expect(theme(page)).toHaveAttribute("data-theme", "dark");
});

test("the dashboard charts take the dark colours", async ({page}) => {
    await page.emulateMedia({colorScheme: "light"});
    await page.goto("/dashboard");
    await page.waitForFunction(() => window.Chart && window.Chart.defaults.scales.x);
    const chartTickColour = () => page.evaluate(() => window.Chart.defaults.scales.x.ticks.color);
    const pageTickColour = () => page.evaluate(() =>
        getComputedStyle(document.documentElement).getPropertyValue("--chart-tick").trim());
    const lightTick = await chartTickColour();

    await page.locator("#appTheme").selectOption("dark");

    await expect.poll(chartTickColour).not.toBe(lightTick);
    expect(await chartTickColour()).toBe(await pageTickColour());
});

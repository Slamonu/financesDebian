const {test, expect} = require("../support/test");

// Issue #114: on a phone the page tabs sat in one row that had to be scrolled sideways, so most pages were off-screen.
// Below 981px the sidebar is now a top bar with a menu button that opens every page in one vertical list.

const PHONE = {width: 390, height: 844};
const PAGES = [
    "/dashboard", "/expenses", "/incomes", "/categories", "/products", "/vendors",
    "/invoice-products", "/history", "/account", "/ai/invoice-reader"
];

test.use({viewport: PHONE});

function menuButton(page) {
    return page.locator("[data-sidebar-toggle]");
}

function pageLink(page, path) {
    return page.locator(`.sidebar-center-group a.sidebar-btn[href="${path}"]`);
}

test("on a phone the page links stay hidden until the menu button is tapped", async ({page}) => {
    await page.goto("/expenses");

    await expect(menuButton(page)).toBeVisible();
    await expect(menuButton(page)).toHaveAttribute("aria-expanded", "false");
    await expect(menuButton(page)).toHaveAttribute("aria-label", "Open menu");
    await expect(pageLink(page, "/products")).toBeHidden();
});

test("the menu shows every page in one list that fits the phone, with no sideways scrolling", async ({page}) => {
    await page.goto("/expenses");

    await menuButton(page).click();

    await expect(menuButton(page)).toHaveAttribute("aria-expanded", "true");
    await expect(menuButton(page)).toHaveAttribute("aria-label", "Close menu");
    let previousTop = -1;
    for (const path of PAGES) {
        const link = pageLink(page, path);
        await expect(link).toBeVisible();
        const box = await link.boundingBox();
        expect(box.x).toBeGreaterThanOrEqual(0);
        expect(box.x + box.width).toBeLessThanOrEqual(PHONE.width);
        expect(box.y).toBeGreaterThan(previousTop); // one below the other, in order
        previousTop = box.y;
    }
    await expect(page.locator("#appLanguage")).toBeVisible();
    await expect(page.locator("#appTheme")).toBeVisible();
    await expect(page.locator("[data-auth-logout]")).toBeVisible();
    const sidewaysOverflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(sidewaysOverflow).toBeLessThanOrEqual(0);
});

test("the menu closes with the menu button and with Escape", async ({page}) => {
    await page.goto("/expenses");

    await menuButton(page).click();
    await menuButton(page).click();
    await expect(pageLink(page, "/products")).toBeHidden();
    await expect(menuButton(page)).toHaveAttribute("aria-expanded", "false");

    await menuButton(page).click();
    await page.keyboard.press("Escape");
    await expect(pageLink(page, "/products")).toBeHidden();
    await expect(menuButton(page)).toBeFocused();
});

test("choosing a page in the menu opens it with the menu closed", async ({page}) => {
    await page.goto("/expenses");

    await menuButton(page).click();
    await pageLink(page, "/products").click();

    await expect(page).toHaveURL(/\/products$/);
    await expect(menuButton(page)).toHaveAttribute("aria-expanded", "false");
    await expect(pageLink(page, "/expenses")).toBeHidden();
});

test("the page behind does not scroll while the menu is open", async ({page}) => {
    await page.goto("/expenses");

    await menuButton(page).click();

    await expect.poll(() => page.evaluate(() => getComputedStyle(document.documentElement).overflowY)).toBe("hidden");
    await page.keyboard.press("Escape");
    await expect.poll(() => page.evaluate(() => getComputedStyle(document.documentElement).overflowY)).not.toBe("hidden");
});

test("the menu button stays at the top after scrolling down the page", async ({page}) => {
    await page.goto("/expenses");

    await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));

    const box = await menuButton(page).boundingBox();
    expect(box.y).toBeGreaterThanOrEqual(0);
    expect(box.y + box.height).toBeLessThanOrEqual(PHONE.height);
});

test("the current page is marked in the menu", async ({page}) => {
    await page.goto("/vendors");

    await menuButton(page).click();

    await expect(pageLink(page, "/vendors")).toHaveAttribute("aria-current", "page");
    await expect(page.locator('.sidebar-btn[aria-current="page"]')).toHaveCount(1);
});

test("the menu button is in Portuguese when the app is", async ({page}) => {
    await page.goto("/expenses?lang=pt");

    await expect(menuButton(page)).toHaveAttribute("aria-label", "Abrir menu");
});

test.describe("on a PC", () => {
    test.use({viewport: {width: 1600, height: 900}});

    test("the sidebar shows every page and no menu button", async ({page}) => {
        await page.goto("/expenses");

        await expect(menuButton(page)).toBeHidden();
        for (const path of PAGES) {
            await expect(pageLink(page, path)).toBeVisible();
        }
        await expect(pageLink(page, "/expenses")).toHaveAttribute("aria-current", "page");
    });
});

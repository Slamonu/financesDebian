const {test, expect} = require("../support/test");

// Issue #99: the Create expense and Create income buttons are disabled while the record is being saved, so a
// double-click (or a second press on a slow network) sends one request and saves one record. The button comes back
// when the server answers, also after an error. The mock API gives the first record created in a test the id 1000.

const NEW_ID = 1000;

/** Holds the next POST to `path` until the returned `release()` is called; other requests go to the mock API. */
async function holdNextPost(page, path) {
    let release;
    const released = new Promise(resolve => {
        release = resolve;
    });
    await page.route(`**${path}`, async route => {
        if (route.request().method() !== "POST") {
            return route.fallback();
        }
        await released;
        return route.fallback();
    });
    return () => release();
}

test.describe("Create expense", () => {
    const submit = page => page.locator('#expenseForm [type="submit"]');

    test.beforeEach(async ({page}) => {
        await page.goto("/expenses");
        await page.locator("#expenseAmount").fill("9.99");
        await page.locator("#expenseDate").fill("2026-12-08");
        await page.locator("#expenseCategorySelect").selectOption("6");
        await page.locator("#expenseDescription").fill("Pão");
    });

    test("a double-click saves one expense", async ({page, api}) => {
        await submit(page).dblclick();

        await expect(page.locator(`#expensesTableBody tr[data-record-id="${NEW_ID}"]`)).toBeVisible();
        expect(api.requestsTo("POST", "/api/expenses")).toHaveLength(1);
    });

    test("pressing Enter again while it is being saved sends nothing more", async ({page, api}) => {
        const release = await holdNextPost(page, "/api/expenses");
        await submit(page).click();
        await expect(submit(page)).toBeDisabled();

        await page.locator("#expenseDescription").press("Enter");
        release();

        await expect(page.locator(`#expensesTableBody tr[data-record-id="${NEW_ID}"]`)).toBeVisible();
        expect(api.requestsTo("POST", "/api/expenses")).toHaveLength(1);
    });

    test("the button is disabled while it is being saved", async ({page}) => {
        const release = await holdNextPost(page, "/api/expenses");

        await submit(page).click();

        await expect(submit(page)).toBeDisabled();
        release();
    });

    test("the button is enabled again once it is saved", async ({page}) => {
        await submit(page).click();
        await expect(page.locator("#financeRecordsStatus")).toHaveText("Expense created.");

        await expect(submit(page)).toBeEnabled();
    });

    test("the button is enabled again after an error, with the error shown", async ({page}) => {
        await page.route("**/api/expenses", route => route.request().method() === "POST"
            ? route.fulfill({status: 500, contentType: "application/json", body: JSON.stringify({message: "Server error"})})
            : route.fallback());

        await submit(page).click();

        await expect(page.locator("#financeRecordsStatus")).toHaveText("Server error");
        await expect(submit(page)).toBeEnabled();
    });
});

test.describe("Create income", () => {
    const submit = page => page.locator('#profitForm [type="submit"]');

    test.beforeEach(async ({page}) => {
        await page.goto("/incomes");
        await page.locator("#profitAmount").fill("150.00");
        await page.locator("#profitDate").fill("2026-12-08");
        await page.locator("#profitCategorySelect").selectOption("11");
    });

    test("a double-click saves one income", async ({page, api}) => {
        await submit(page).dblclick();

        await expect(page.locator(`#profitsTableBody tr[data-record-id="${NEW_ID}"]`)).toBeVisible();
        expect(api.requestsTo("POST", "/api/profits")).toHaveLength(1);
    });

    test("the button is disabled while it is being saved", async ({page}) => {
        const release = await holdNextPost(page, "/api/profits");

        await submit(page).click();

        await expect(submit(page)).toBeDisabled();
        release();
    });

    test("the button is enabled again after an error", async ({page}) => {
        await page.route("**/api/profits", route => route.request().method() === "POST"
            ? route.fulfill({status: 500, contentType: "application/json", body: JSON.stringify({message: "Server error"})})
            : route.fallback());

        await submit(page).click();

        await expect(page.locator("#financeRecordsStatus")).toHaveText("Server error");
        await expect(submit(page)).toBeEnabled();
    });
});

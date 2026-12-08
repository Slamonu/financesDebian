const {test, expect} = require("../support/test");

// Issue #101: each new expense or income is sent with a clientRequestId (a UUID). After a failed save the next
// attempt sends the same id, so if the first one did reach the server it returns that record instead of saving a
// second one; after a successful save the next record gets a new id.

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

/** Bodies of the POSTs to `path`; the first `failures` of them answer 503, the rest reach the mock API. */
async function recordPosts(page, path, failures = 0) {
    const posts = [];
    await page.route(`**${path}`, route => {
        if (route.request().method() !== "POST") {
            return route.fallback();
        }
        posts.push(route.request().postDataJSON());
        return posts.length <= failures
            ? route.fulfill({status: 503, contentType: "application/json", body: JSON.stringify({message: "Server unavailable"})})
            : route.fallback();
    });
    return posts;
}

test.describe("Create expense", () => {
    const submit = page => page.locator('#expenseForm [type="submit"]');

    async function fillCoffee(page, description = "Café") {
        await page.locator("#expenseAmount").fill("0.80");
        await page.locator("#expenseDate").fill("2026-12-08");
        await page.locator("#expenseCategorySelect").selectOption("6");
        await page.locator("#expenseDescription").fill(description);
    }

    test.beforeEach(async ({page}) => {
        await page.goto("/expenses");
    });

    test("sends a client request id", async ({page}) => {
        const posts = await recordPosts(page, "/api/expenses");
        await fillCoffee(page);

        await submit(page).click();

        await expect(page.locator("#financeRecordsStatus")).toHaveText("Expense created.");
        expect(posts[0].clientRequestId).toMatch(UUID);
    });

    test("trying again after a failed save sends the same id", async ({page}) => {
        const posts = await recordPosts(page, "/api/expenses", 1);
        await fillCoffee(page);
        await submit(page).click();
        await expect(page.locator("#financeRecordsStatus")).toHaveText("Server unavailable");

        await submit(page).click();

        await expect(page.locator("#financeRecordsStatus")).toHaveText("Expense created.");
        expect(posts).toHaveLength(2);
        expect(posts[1].clientRequestId).toBe(posts[0].clientRequestId);
    });

    test("the next expense gets a new id", async ({page}) => {
        const posts = await recordPosts(page, "/api/expenses");
        await fillCoffee(page, "Café");
        await submit(page).click();
        await expect(page.locator("#financeRecordsStatus")).toHaveText("Expense created.");

        await fillCoffee(page, "Pastel de nata");
        await submit(page).click();

        await expect.poll(() => posts.length).toBe(2);
        expect(posts[1].clientRequestId).toMatch(UUID);
        expect(posts[1].clientRequestId).not.toBe(posts[0].clientRequestId);
    });
});

test.describe("Create income", () => {
    const submit = page => page.locator('#profitForm [type="submit"]');

    async function fillSalary(page) {
        await page.locator("#profitAmount").fill("150.00");
        await page.locator("#profitDate").fill("2026-12-08");
        await page.locator("#profitCategorySelect").selectOption("11");
    }

    test.beforeEach(async ({page}) => {
        await page.goto("/incomes");
    });

    test("trying again after a failed save sends the same id", async ({page}) => {
        const posts = await recordPosts(page, "/api/profits", 1);
        await fillSalary(page);
        await submit(page).click();
        await expect(page.locator("#financeRecordsStatus")).toHaveText("Server unavailable");

        await submit(page).click();

        await expect(page.locator("#financeRecordsStatus")).toHaveText("Income created.");
        expect(posts[0].clientRequestId).toMatch(UUID);
        expect(posts[1].clientRequestId).toBe(posts[0].clientRequestId);
    });

    test("the next income gets a new id", async ({page}) => {
        const posts = await recordPosts(page, "/api/profits");
        await fillSalary(page);
        await submit(page).click();
        await expect(page.locator("#financeRecordsStatus")).toHaveText("Income created.");

        await fillSalary(page);
        await submit(page).click();

        await expect.poll(() => posts.length).toBe(2);
        expect(posts[1].clientRequestId).not.toBe(posts[0].clientRequestId);
    });
});

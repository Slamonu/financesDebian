const {test, expect} = require("../support/test");

const expenseRow = (page, id) => page.locator(`#expenseCategoriesTableBody tr[data-category-id="${id}"]`);
const unitRow = (page, id) => page.locator(`#unitsTableBody tr[data-unit-id="${id}"]`);

test.describe("categories and units", () => {
    test.beforeEach(async ({page}) => {
        await page.goto("/categories");
        await expect(page.locator("#expenseCategoriesTableBody tr[data-category-id]")).toHaveCount(7);
    });

    test("all rows are read-only until Edit is clicked", async ({page}) => {
        await expect(page.locator("#expenseCategoriesTableBody input, #incomeCategoriesTableBody input, #unitsTableBody input"))
            .toHaveCount(0);
        await expect(expenseRow(page, 20).locator("[data-category-edit]")).toBeVisible();
        await expect(unitRow(page, 2).locator("[data-unit-edit]")).toBeVisible();
    });

    test("Edit focuses the name, Escape cancels and Enter saves", async ({page, api}) => {
        await expenseRow(page, 20).locator("[data-category-edit]").click();
        const input = expenseRow(page, 20).locator("[data-category-name]");
        await expect(input).toBeFocused();

        await input.fill("Fruta");
        await input.press("Escape");
        await expect(expenseRow(page, 20)).toContainText("Frutas e legumes");
        expect(api.requestsTo("PUT", "/api/categories/")).toHaveLength(0);

        await expenseRow(page, 20).locator("[data-category-edit]").click();
        await expenseRow(page, 20).locator("[data-category-name]").fill("Fruta e legumes");
        await expenseRow(page, 20).locator("[data-category-name]").press("Enter");

        await expect(expenseRow(page, 20)).toContainText("Fruta e legumes");
        await expect(expenseRow(page, 20).locator("input")).toHaveCount(0);
        expect(api.requestsTo("PUT", "/api/categories/20")[0].body)
            .toEqual({name: "Fruta e legumes", type: "EXPENSE", parentCategoryId: 6, excludedFromCharts: false});
    });

    test("editing one row keeps the other rows read-only", async ({page}) => {
        await expenseRow(page, 20).locator("[data-category-edit]").click();
        await unitRow(page, 2).locator("[data-unit-edit]").click();

        await expect(page.locator('tbody input[type="text"]')).toHaveCount(2);
        await unitRow(page, 2).locator("[data-unit-cancel]").click();
        await expect(page.locator('tbody input[type="text"]')).toHaveCount(1);
        await expect(expenseRow(page, 20)).toHaveClass(/is-editing/);
    });

    test("units are renamed with the Save button", async ({page, api}) => {
        await unitRow(page, 4).locator("[data-unit-edit]").click();
        await unitRow(page, 4).locator("[data-unit-name]").fill("L");
        await unitRow(page, 4).locator("[data-unit-save]").click();

        await expect(unitRow(page, 4)).toContainText("L");
        expect(api.requestsTo("PUT", "/api/units/4")[0].body).toEqual({name: "L"});
    });
});

// A category can be left out of the dashboard charts (e.g. a balance adjustment).
test.describe("leaving a category out of the charts", () => {
    test.beforeEach(async ({page, api}) => {
        api.state.categories.push(
            {id: 90, name: "Ajuste de saldo", type: "EXPENSE", parentCategoryId: null, excludedFromCharts: true});
        await page.goto("/categories");
        await expect(page.locator("#expenseCategoriesTableBody tr[data-category-id]")).toHaveCount(8);
    });

    test("a new category can be left out of the charts", async ({page, api}) => {
        await page.locator("#expenseCategoryName").fill("Transferências internas");
        await page.locator("#expenseCategoryExcludedFromCharts").check();
        await page.locator('#expenseCategoryForm [type="submit"]').click();

        await expect.poll(() => api.requestsTo("POST", "/api/categories").length).toBe(1);
        expect(api.requestsTo("POST", "/api/categories")[0].body).toEqual(
            {name: "Transferências internas", type: "EXPENSE", parentCategoryId: null, excludedFromCharts: true});
    });

    test("a category left out of the charts says so", async ({page}) => {
        await expect(expenseRow(page, 90).locator("[data-category-excluded]")).toBeVisible();
        await expect(expenseRow(page, 20).locator("[data-category-excluded]")).toHaveCount(0);
    });

    test("Edit can put a category back in the charts", async ({page, api}) => {
        await expenseRow(page, 90).locator("[data-category-edit]").click();
        const checkbox = expenseRow(page, 90).locator("[data-category-excluded-input]");
        await expect(checkbox).toBeChecked();

        await checkbox.uncheck();
        await expenseRow(page, 90).locator("[data-category-save]").click();

        await expect(expenseRow(page, 90).locator("[data-category-excluded]")).toHaveCount(0);
        expect(api.requestsTo("PUT", "/api/categories/90")[0].body).toEqual(
            {name: "Ajuste de saldo", type: "EXPENSE", parentCategoryId: null, excludedFromCharts: false});
    });
});

// Regression: long names in read-only rows pushed the Edit/Delete buttons out of the panel.
for (const width of [1920, 1366, 1100]) {
    test(`tables stay inside their panels and actions stay visible at ${width}px`, async ({page}) => {
        await page.setViewportSize({width, height: 900});
        await page.goto("/categories");
        await expect(page.locator("#expenseCategoriesTableBody tr[data-category-id]")).toHaveCount(7);

        await expenseRow(page, 40).locator("[data-category-edit]").click(); // edit mode is the widest layout

        for (const scroll of await page.locator(".table-scroll").all()) {
            const overflow = await scroll.evaluate(element => element.scrollWidth - element.clientWidth);
            expect(overflow).toBeLessThanOrEqual(0);
        }
        for (const button of await page.locator(".reference-table [data-category-delete], .reference-table [data-unit-delete]").all()) {
            const panel = await button.evaluate(element => element.closest(".panel").getBoundingClientRect().right);
            const box = await button.boundingBox();
            expect(box.x + box.width).toBeLessThanOrEqual(panel);
        }
    });
}

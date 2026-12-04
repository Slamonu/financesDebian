const {test, expect} = require("../support/test");

// Issue #90: the Subcategory search filter labels every option "Category / Subcategory".
// Reference categories: Supermercado (Frutas e legumes, Bebidas), Transporte (Combustível),
// Eletrónica e eletrodomésticos (Acessórios eletrónicos); income: Reembolsos (Reembolso de compras).

const subcategoryFilterOptions = page => page.locator("#expenseFilterSubcategorySelect option");

test.describe("expenses subcategory filter", () => {
    test.beforeEach(async ({page}) => {
        await page.goto("/expenses");
        await expect(subcategoryFilterOptions(page)).toHaveCount(5);
    });

    test("names each subcategory's category, sorted by category and then subcategory", async ({page}) => {
        await expect(subcategoryFilterOptions(page)).toHaveText([
            "All subcategories",
            "Eletrónica e eletrodomésticos / Acessórios eletrónicos",
            "Supermercado / Bebidas",
            "Supermercado / Frutas e legumes",
            "Transporte / Combustível"
        ]);
    });

    test("keeps the category in the label once a category is chosen", async ({page}) => {
        await page.locator("#expenseFilterCategorySelect").selectOption("6");

        await expect(subcategoryFilterOptions(page)).toHaveText([
            "All subcategories",
            "Supermercado / Bebidas",
            "Supermercado / Frutas e legumes"
        ]);
    });

    test("the New expense form still lists plain subcategory names", async ({page}) => {
        await page.locator("#expenseCategorySelect").selectOption("6");

        await expect(page.locator("#expenseSubcategorySelect option")).toHaveText([
            "Select a subcategory",
            "Bebidas",
            "Frutas e legumes"
        ]);
    });
});

test("the incomes subcategory filter names each subcategory's category", async ({page}) => {
    await page.goto("/incomes");

    await expect(page.locator("#profitFilterSubcategorySelect option")).toHaveText([
        "All subcategories",
        "Reembolsos / Reembolso de compras"
    ]);
});

// Issue #91: the filters apply as soon as one changes; there is no Apply filters button.

function addExpenses(api) {
    api.state.expenses.push(
        {id: 701, amount: 12.50, date: "2026-02-18", category: "Bebidas", categoryId: 21, description: "Café",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false},
        {id: 702, amount: 40.00, date: "2026-03-05", category: "Combustível", categoryId: 30, description: "Gasolina",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false},
        {id: 703, amount: 3.20, date: "2026-03-10", category: "Frutas e legumes", categoryId: 20, description: "Mercado",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false}
    );
}

/** Ids of the rows a table shows, sorted, so the assertions don't depend on the table's order. */
async function shownIds(page, tableBodyId) {
    const ids = await page.locator(`#${tableBodyId} tr[data-record-id]`)
        .evaluateAll(rows => rows.map(row => Number(row.dataset.recordId)));
    return ids.sort((first, second) => first - second);
}

test.describe("expenses filters apply on change", () => {
    test.beforeEach(async ({page, api}) => {
        addExpenses(api);
        await page.goto("/expenses");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(3);
    });

    test("there is no Apply filters button, only Clear", async ({page}) => {
        await expect(page.locator('#expenseFilterForm [type="submit"]')).toHaveCount(0);
        await expect(page.locator('#expenseFilterForm [type="reset"]')).toBeVisible();
    });

    test("choosing a subcategory filters the table", async ({page}) => {
        await page.locator("#expenseFilterSubcategorySelect").selectOption("30");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);
    });

    test("typing in the search box filters the table and its total", async ({page}) => {
        await page.locator("#expenseSearchQuery").fill("gasolina");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);
        await expect(page.locator("#expensesTableTotal")).toHaveText("€40.00");
    });

    test("changing Date after filters the table", async ({page}) => {
        await page.locator("#expenseDateFrom").fill("2026-03-01");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702, 703]);
    });

    test("changing Date before filters the table", async ({page}) => {
        await page.locator("#expenseDateTo").fill("2026-03-06");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701, 702]);
    });

    test("changing Amount more than filters the table", async ({page}) => {
        await page.locator("#expenseAmountMin").fill("10");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701, 702]);
    });

    test("changing Amount less than filters the table", async ({page}) => {
        await page.locator("#expenseAmountMax").fill("20");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701, 703]);
    });

    test("Clear shows every expense again", async ({page}) => {
        await page.locator("#expenseSearchQuery").fill("gasolina");
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);

        await page.locator('#expenseFilterForm [type="reset"]').click();

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701, 702, 703]);
    });
});

test.describe("incomes filters apply on change", () => {
    test.beforeEach(async ({page, api}) => {
        api.state.profits.push(
            {id: 601, amount: 1400.00, date: "2026-09-30", category: "Subsídio de alimentação", categoryId: 11, description: "Setembro"},
            {id: 602, amount: 25.00, date: "2026-10-02", category: "Reembolso de compras", categoryId: 12, description: "Devolução"}
        );
        await page.goto("/incomes");
        await expect(page.locator("#profitsTableBody tr[data-record-id]")).toHaveCount(2);
    });

    test("there is no Apply filters button, only Clear", async ({page}) => {
        await expect(page.locator('#profitFilterForm [type="submit"]')).toHaveCount(0);
        await expect(page.locator('#profitFilterForm [type="reset"]')).toBeVisible();
    });

    test("choosing a subcategory filters the table", async ({page}) => {
        await page.locator("#profitFilterSubcategorySelect").selectOption("12");

        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([602]);
    });

    test("changing Date after filters the table", async ({page}) => {
        await page.locator("#profitDateFrom").fill("2026-10-01");

        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([602]);
    });

    test("changing Amount more than filters the table", async ({page}) => {
        await page.locator("#profitAmountMin").fill("100");

        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([601]);
    });
});

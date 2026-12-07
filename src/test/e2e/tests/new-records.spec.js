const {test, expect, MINIMAL_PDF} = require("../support/test");

// Issue #98: a record you add always shows up in its table. After saving, the table goes to the page that holds the
// new row, scrolls to it and highlights it (class is-new); a filter or search that would hide it is cleared.
// The mock API gives the first record created in a test the id 1000.

const NEW_ID = 1000;

/** Twelve expenses or incomes, so a page of 10 rows is full and the new record lands on page 2. */
function twelveRecords(categoryId, category) {
    return Array.from({length: 12}, (_, index) => ({
        id: 700 + index,
        amount: 10 + index,
        date: `2026-11-${String(20 - index).padStart(2, "0")}`,
        category,
        categoryId,
        description: `Registo ${index + 1}`,
        invoiceProductDocumentId: null,
        hasInvoiceAttachment: false
    }));
}

test.describe("a new expense", () => {
    const row = (page, id) => page.locator(`#expensesTableBody tr[data-record-id="${id}"]`);

    test.beforeEach(async ({page, api}) => {
        api.state.expenses.push(...twelveRecords(6, "Supermercado"));
        await page.goto("/expenses");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(10);
    });

    async function createExpense(page, description) {
        await page.locator("#expenseAmount").fill("9.99");
        await page.locator("#expenseDate").fill("2026-01-05");
        await page.locator("#expenseCategorySelect").selectOption("6");
        await page.locator("#expenseDescription").fill(description);
        await page.locator('#expenseForm [type="submit"]').click();
    }

    test("is shown on the page that holds it", async ({page}) => {
        await createExpense(page, "Pão");

        await expect(row(page, NEW_ID)).toBeVisible();
    });

    test("is highlighted", async ({page}) => {
        await createExpense(page, "Pão");

        await expect(row(page, NEW_ID)).toHaveClass(/is-new/);
    });

    test("clears a search that would hide it", async ({page}) => {
        await page.locator("#expenseSearchQuery").fill("Registo 3");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(1);

        await createExpense(page, "Pão");

        await expect(row(page, NEW_ID)).toBeVisible();
        await expect(page.locator("#expenseSearchQuery")).toHaveValue("");
    });

    test("keeps a filter that still shows it", async ({page}) => {
        await page.locator("#expenseFilterCategorySelect").selectOption("6");

        await createExpense(page, "Pão");

        await expect(row(page, NEW_ID)).toBeVisible();
        await expect(page.locator("#expenseFilterCategorySelect")).toHaveValue("6");
    });

    test("keeps the Expense created message", async ({page}) => {
        await createExpense(page, "Pão");
        await expect(row(page, NEW_ID)).toBeVisible();

        await expect(page.locator("#financeRecordsStatus")).toHaveText("Expense created.");
    });
});

test.describe("a new income", () => {
    const row = (page, id) => page.locator(`#profitsTableBody tr[data-record-id="${id}"]`);

    test.beforeEach(async ({page, api}) => {
        api.state.profits.push(...twelveRecords(11, "Subsídio de alimentação"));
        await page.goto("/incomes");
        await expect(page.locator("#profitsTableBody tr[data-record-id]")).toHaveCount(10);
    });

    test("is shown on the page that holds it, highlighted", async ({page}) => {
        await page.locator("#profitAmount").fill("150.00");
        await page.locator("#profitDate").fill("2026-01-05");
        await page.locator("#profitCategorySelect").selectOption("11");
        await page.locator('#profitForm [type="submit"]').click();

        await expect(row(page, NEW_ID)).toHaveClass(/is-new/);
    });
});

test.describe("a new product", () => {
    const row = (page, id) => page.locator(`#productsTableBody tr[data-product-id="${id}"]`);

    test.beforeEach(async ({page, api}) => {
        await page.goto("/products");
        await expect(page.locator("#productsTableBody tr[data-product-id]")).toHaveCount(api.state.products.length);
        await page.locator("#productSearchQuery").fill("banana");
        await expect(page.locator("#productsTableBody tr[data-product-id]")).toHaveCount(1);

        await page.locator("#toggleProductForm").click();
        await page.locator("#productName").fill("Pêra rocha");
        await page.locator("#productCategoryPicker .category-picker-toggle").click();
        await page.locator(".category-picker-search").fill("frutas");
        await page.locator(".category-picker-search").press("Enter");
        await page.locator("#productUnitSelect").selectOption({label: "kg"});
        await page.locator('#productForm [type="submit"]').click();
    });

    test("is shown even when the search would hide it, and the search is cleared", async ({page}) => {
        await expect(row(page, NEW_ID)).toBeVisible();
        await expect(page.locator("#productSearchQuery")).toHaveValue("");
    });

    test("is highlighted", async ({page}) => {
        await expect(row(page, NEW_ID)).toHaveClass(/is-new/);
    });
});

test("a new vendor is highlighted", async ({page}) => {
    await page.goto("/vendors");
    await page.locator("#toggleVendorForm").click();
    await page.locator("#vendorName").fill("Continente Ferrara Plaza");
    await page.locator('#vendorForm [type="submit"]').click();

    await expect(page.locator(`#vendorsTableBody tr[data-vendor-id="${NEW_ID}"]`)).toHaveClass(/is-new/);
});

test.describe("a new category or unit", () => {
    test.beforeEach(async ({page}) => {
        await page.goto("/categories");
        await expect(page.locator("#expenseCategoriesTableBody tr[data-category-id]")).toHaveCount(7);
    });

    test("a new category is shown even when the search would hide it", async ({page}) => {
        await page.locator("#categoriesSearchInput").fill("Combust");
        await page.locator("#expenseCategoryName").fill("Transferências internas");
        await page.locator('#expenseCategoryForm [type="submit"]').click();

        await expect(page.locator(`#expenseCategoriesTableBody tr[data-category-id="${NEW_ID}"]`)).toBeVisible();
        await expect(page.locator("#categoriesSearchInput")).toHaveValue("");
    });

    test("a new category is highlighted", async ({page}) => {
        await page.locator("#incomeCategoryName").fill("Prémios");
        await page.locator('#incomeCategoryForm [type="submit"]').click();

        await expect(page.locator(`#incomeCategoriesTableBody tr[data-category-id="${NEW_ID}"]`)).toHaveClass(/is-new/);
    });

    test("a new unit is highlighted", async ({page}) => {
        await page.locator("#unitName").fill("cx");
        await page.locator('#unitForm [type="submit"]').click();

        await expect(page.locator(`#unitsTableBody tr[data-unit-id="${NEW_ID}"]`)).toHaveClass(/is-new/);
    });
});

test("a new purchase invoice is highlighted in the saved documents", async ({page}) => {
    await page.goto("/invoice-products");
    await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
    await page.locator("#invoiceProductVendor").selectOption("20");
    await page.locator("#invoiceProductPurchaseDate").fill("2026-02-15");
    const line = page.locator("#invoiceProductRows .invoice-product-row").first();
    await line.locator('[data-product-field="name"]').fill("Água 1 L");
    await line.locator('[data-product-field="unit"]').selectOption({label: "un."});
    await line.locator('[data-product-field="quantity"]').fill("2");
    await line.locator('[data-product-field="unitPrice"]').fill("0.50");
    await page.locator('#invoiceProductRowsForm [type="submit"]').click();

    await expect(page.locator(`#invoiceProductsTableBody tr[data-document-id="${NEW_ID}"]`)).toHaveClass(/is-new/);
});

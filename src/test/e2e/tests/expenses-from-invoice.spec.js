const {test, expect} = require("../support/test");

// Issue #87: an expense created from a purchase invoice keeps the invoice detail.
// Issue #88: that expense has no category of its own; each item carries its catalog product's category.
// Reference data has purchase invoice 501 (Mercadona, 2.45, linked line) without an expense; each test adds
// purchase invoice 502 (Repsol, 2 linked lines, 60.80) with expense 801, plain expense 802 (Bebidas),
// and purchase invoice 503 (Lidl, 1.30) whose second line isn't linked to a catalog product.

function addRepsolInvoiceWithExpense(api) {
    api.state.invoiceDocuments.push({
        id: 502,
        originalFilename: "talao-repsol.pdf",
        contentType: "application/pdf",
        sizeBytes: 1024,
        uploadedAt: "2026-02-20T09:00:00Z",
        vendorId: 30,
        vendorName: "Repsol Makro Gaia",
        purchaseDate: "2026-02-20",
        productCount: 2,
        products: [
            {id: 9002, productId: 103, name: "Gasolina 95", quantity: 30.94, unit: "l", unitPrice: 1.9392, discountAmount: null, totalPrice: 60.00, notes: null},
            {id: 9003, productId: 102, name: "Água 1,5L", quantity: 2, unit: "un.", unitPrice: 0.45, discountAmount: 0.10, totalPrice: 0.80, notes: null}
        ]
    }, {
        id: 503,
        originalFilename: "talao-lidl.pdf",
        contentType: "application/pdf",
        sizeBytes: 512,
        uploadedAt: "2026-02-15T11:00:00Z",
        vendorId: 20,
        vendorName: "Lidl Penafiel",
        purchaseDate: "2026-02-15",
        productCount: 2,
        products: [
            {id: 9004, productId: 102, name: "Água 1 L", quantity: 2, unit: "un.", unitPrice: 0.5, discountAmount: null, totalPrice: 1.00, notes: null},
            {id: 9005, productId: null, name: "Saco de papel", quantity: 1, unit: "un.", unitPrice: 0.3, discountAmount: null, totalPrice: 0.30, notes: null}
        ]
    });
    api.state.expenses.push(
        {id: 801, amount: 60.80, date: "2026-02-20", category: null, categoryId: null, description: "Repsol",
            invoiceProductDocumentId: 502, hasInvoiceAttachment: false},
        {id: 802, amount: 12.50, date: "2026-02-18", category: "Bebidas", categoryId: 21, description: "Café",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false}
    );
}

const expenseRows = page => page.locator("#expensesTableBody tr[data-record-id]");
const expenseRow = (page, id) => page.locator(`#expensesTableBody tr[data-record-id="${id}"]`);
const LIDL_OPTION = "2026-02-15 · Lidl Penafiel · €1.30 · link every item to a product first";

async function filterExpenses(page, categoryId, subcategoryId) {
    await page.locator("#expenseFilterCategorySelect").selectOption(categoryId);
    if (subcategoryId) {
        await page.locator("#expenseFilterSubcategorySelect").selectOption(subcategoryId);
    }
    // The filters apply as soon as they change (#91).
}

test.describe("expenses page", () => {
    test.beforeEach(async ({page, api}) => {
        addRepsolInvoiceWithExpense(api);
        await page.goto("/expenses");
        await expect(expenseRows(page)).toHaveCount(2);
    });

    test("an expense created from an invoice names the vendor and expands to every line", async ({page}) => {
        const toggle = page.locator('[data-invoice-toggle="801"]');
        const detail = page.locator('[data-invoice-detail-for="801"]');
        await expect(toggle).toHaveText("Invoice · Repsol Makro Gaia · 2 items");
        await expect(detail).toBeHidden();

        await toggle.click();

        await expect(detail).toBeVisible();
        await expect(toggle).toHaveAttribute("aria-expanded", "true");
        await expect(detail.locator("tbody tr")).toHaveCount(2);
        await expect(detail.locator("tbody tr").first()).toContainText("Gasolina 95");
        await expect(detail.locator("tbody tr").nth(1)).toContainText("Água 1,5L");
        await expect(detail.locator("tfoot")).toContainText("€60.80");

        await toggle.click();
        await expect(detail).toBeHidden();
    });

    test("plain expenses have no invoice badge", async ({page}) => {
        await expect(page.locator('[data-invoice-toggle="802"]')).toHaveCount(0);
        await expect(page.locator('[data-invoice-detail-for="802"]')).toHaveCount(0);
    });

    test("searching finds an expense by a product on its invoice", async ({page}) => {
        await page.locator("#expenseSearchQuery").fill("gasolina");

        await expect(expenseRows(page)).toHaveCount(1);
        await expect(expenseRows(page).first()).toHaveAttribute("data-record-id", "801");
    });

    test("the picker lists only invoices without an expense and fills amount, date and description", async ({page}) => {
        const picker = page.locator("#expenseInvoiceSelect");
        await expect(picker.locator("option")).toHaveText([
            "None (plain expense)",
            "2026-03-01 · Mercadona Paços de Ferreira · €2.45",
            LIDL_OPTION
        ]);

        await picker.selectOption("501");

        await expect(page.locator("#expenseAmount")).toHaveValue("2.45");
        await expect(page.locator("#expenseAmount")).toHaveJSProperty("readOnly", true);
        await expect(page.locator("#expenseDate")).toHaveValue("2026-03-01");
        await expect(page.locator("#expenseDescription")).toHaveValue("Mercadona Paços de Ferreira");
        await expect(page.locator("#expenseInvoiceHint")).toBeVisible();

        await picker.selectOption("");

        await expect(page.locator("#expenseAmount")).toHaveJSProperty("readOnly", false);
        await expect(page.locator("#expenseInvoiceHint")).toBeHidden();
    });

    test("a description the user typed is kept when an invoice is chosen", async ({page}) => {
        await page.locator("#expenseDescription").fill("Fruta da semana");

        await page.locator("#expenseInvoiceSelect").selectOption("501");

        await expect(page.locator("#expenseDescription")).toHaveValue("Fruta da semana");
    });

    test("creating the expense sends the invoice and no category, and the invoice leaves the picker", async ({page, api}) => {
        await page.locator("#expenseInvoiceSelect").selectOption("501");

        await page.locator('#expenseForm [type="submit"]').click();

        await expect(expenseRows(page)).toHaveCount(3);
        const [request] = api.requestsTo("POST", "/api/expenses");
        expect(request.body).toMatchObject({invoiceProductDocumentId: 501, amount: 2.45, date: "2026-03-01"});
        expect(request.body.categoryId ?? null).toBeNull();
        expect(request.body.category ?? null).toBeNull();
        await expect(page.locator("#expenseInvoiceSelect option")).toHaveText(["None (plain expense)", LIDL_OPTION]);
        await expect(page.locator("#expenseAmount")).toHaveJSProperty("readOnly", false);
    });

    test("choosing an invoice hides the category fields", async ({page}) => {
        const picker = page.locator("#expenseInvoiceSelect");

        await picker.selectOption("501");

        await expect(page.locator("#expenseCategorySelect")).toBeHidden();
        await expect(page.locator("#expenseSubcategorySelect")).toBeHidden();

        await picker.selectOption("");

        await expect(page.locator("#expenseCategorySelect")).toBeVisible();
        await expect(page.locator("#expenseSubcategorySelect")).toBeVisible();
    });

    test("an invoice with an item not linked to a product can't be picked", async ({page}) => {
        await expect(page.locator('#expenseInvoiceSelect option[value="503"]')).toBeDisabled();
    });

    test("an invoice expense shows its items' categories instead of its own", async ({page}) => {
        await expect(expenseRow(page, 801).locator("td").nth(1))
            .toHaveText("Transporte / Combustível, Supermercado / Bebidas");
        await expect(expenseRow(page, 802).locator("td").nth(1)).toHaveText("Supermercado / Bebidas");
    });

    test("the expanded invoice shows each item's category", async ({page}) => {
        await page.locator('[data-invoice-toggle="801"]').click();

        const lines = page.locator('[data-invoice-detail-for="801"] tbody tr');
        await expect(lines.first()).toContainText("Transporte / Combustível");
        await expect(lines.nth(1)).toContainText("Supermercado / Bebidas");
    });

    // Issue #104: the scanned image or PDF of the invoice opens from the expense.
    test("the expanded invoice opens the invoice's stored file in a new tab", async ({page, api}) => {
        await page.locator('[data-invoice-toggle="801"]').click();
        const openFile = page.locator('[data-invoice-file="502"]');
        await expect(openFile).toHaveText("Open invoice file");

        const popup = page.context().waitForEvent("page");
        await openFile.click();
        await popup;

        expect(api.requestsTo("GET", "/api/invoice-products/502/file")).toHaveLength(1);
    });

    test("filtering by a category shows only an invoice's matching items and their subtotal", async ({page}) => {
        await filterExpenses(page, "3");

        await expect(expenseRows(page)).toHaveCount(1);
        await expect(expenseRow(page, 801).locator("td").nth(3)).toHaveText("€60.00");
        await expect(page.locator('[data-invoice-toggle="801"]')).toHaveText("Invoice · Repsol Makro Gaia · 1 of 2 items");

        await page.locator('[data-invoice-toggle="801"]').click();

        const detail = page.locator('[data-invoice-detail-for="801"]');
        await expect(detail.locator("tbody tr")).toHaveCount(1);
        await expect(detail.locator("tbody tr").first()).toContainText("Gasolina 95");
        await expect(detail.locator("tfoot")).toContainText("€60.00");
    });

    test("filtering by a subcategory matches invoice items and plain expenses alike", async ({page}) => {
        await filterExpenses(page, "6", "21");

        await expect(expenseRows(page)).toHaveCount(2);
        await expect(expenseRow(page, 801).locator("td").nth(3)).toHaveText("€0.80");
        await expect(expenseRow(page, 802).locator("td").nth(3)).toHaveText("€12.50");
    });

    test("editing an invoice expense has no category to change and sends none", async ({page, api}) => {
        await page.locator('#expensesTableBody [data-record-edit][data-record-id="801"]').click();
        const editing = page.locator("#expensesTableBody tr.is-editing");
        await expect(editing.locator("[data-edit-category-select]")).toHaveCount(0);

        await editing.locator("[data-edit-description]").fill("Repsol A4");
        await editing.locator("[data-record-save]").click();

        await expect(page.locator("#expensesTableBody tr.is-editing")).toHaveCount(0);
        const [request] = api.requestsTo("PUT", "/api/expenses/801");
        expect(request.body).toMatchObject({description: "Repsol A4"});
        expect(request.body.categoryId ?? null).toBeNull();
    });

    test("editing an invoice expense keeps the amount read-only", async ({page}) => {
        await page.locator('#expensesTableBody [data-record-edit][data-record-id="801"]').click();

        await expect(page.locator("#expensesTableBody tr.is-editing [data-edit-amount]")).toHaveJSProperty("readOnly", true);
    });

    test("editing a plain expense keeps the amount editable", async ({page}) => {
        await page.locator('#expensesTableBody [data-record-edit][data-record-id="802"]').click();

        await expect(page.locator("#expensesTableBody tr.is-editing [data-edit-amount]")).toHaveJSProperty("readOnly", false);
    });
});

test.describe("links from the Invoice products page", () => {
    test.beforeEach(async ({api}) => {
        addRepsolInvoiceWithExpense(api);
    });

    test("?fromInvoice= chooses that invoice in the New expense form", async ({page}) => {
        await page.goto("/expenses?fromInvoice=501");

        await expect(page.locator("#expenseInvoiceSelect")).toHaveValue("501");
        await expect(page.locator("#expenseAmount")).toHaveValue("2.45");
    });

    test("?expense= opens that expense's invoice lines", async ({page}) => {
        await page.goto("/expenses?expense=801");

        await expect(page.locator('[data-invoice-detail-for="801"]')).toBeVisible();
    });

    test("saved invoices offer Create expense, or View expense once one exists", async ({page}) => {
        await page.goto("/invoice-products");

        await expect(page.locator('[data-create-expense="501"]')).toHaveAttribute("href", "/expenses?fromInvoice=501");
        await expect(page.locator('[data-view-expense="801"]')).toHaveAttribute("href", "/expenses?expense=801");
        await expect(page.locator('[data-create-expense="502"]')).toHaveCount(0);
    });

    test("an invoice with an item not linked to a product says so instead of offering Create expense", async ({page}) => {
        await page.goto("/invoice-products");

        await expect(page.locator('[data-create-expense="503"]')).toHaveCount(0);
        await expect(page.locator('[data-create-expense-blocked="503"]'))
            .toHaveText("Link every item to a product to create its expense");
    });

    test("deleting an invoice that has an expense explains why it was refused", async ({page}) => {
        await page.goto("/invoice-products");
        page.once("dialog", dialog => dialog.accept());

        await page.locator('[data-delete-document="502"]').click();

        await expect(page.locator("#invoiceProductsStatus")).toHaveText("This purchase invoice is used by an expense. Delete that expense first.");
        await expect(page.locator('[data-delete-document="502"]')).toHaveCount(1);
    });
});

const {test, expect} = require("../support/test");

// Issue #93: an expense created from a purchase invoice with items in many categories, or a long description,
// must not stretch the table past its panel (which pushed Description, Amount and Edit/Delete off-screen and
// stacked Edit over Delete). Purchase invoice 504 has items in four categories; expense 804 comes from it,
// plain expense 805 has a long description.

const LONG_DESCRIPTION = "Compra mensal no hipermercado com produtos de limpeza, higiene, mercearia e congelados ".repeat(3).trim();

function addExpenses(api) {
    api.state.invoiceDocuments.push({
        id: 504,
        originalFilename: "talao-continente.pdf",
        contentType: "application/pdf",
        sizeBytes: 1024,
        uploadedAt: "2026-09-05T10:00:00Z",
        vendorId: 20,
        vendorName: "Lidl Penafiel",
        purchaseDate: "2026-09-05",
        productCount: 4,
        products: [
            {id: 9011, productId: 102, name: "Água 1 L", quantity: 1, unit: "un.", unitPrice: 0.5, discountAmount: null, totalPrice: 0.50, notes: null},
            {id: 9012, productId: 101, name: "Banana", quantity: 1.9, unit: "kg", unitPrice: 1.29, discountAmount: null, totalPrice: 2.45, notes: null},
            {id: 9013, productId: 105, name: "Cabo coaxial de antena", quantity: 1, unit: "un.", unitPrice: 14.99, discountAmount: null, totalPrice: 14.99, notes: null},
            {id: 9014, productId: 103, name: "Gasolina 95", quantity: 27.49, unit: "l", unitPrice: 1.819, discountAmount: null, totalPrice: 50.00, notes: null}
        ]
    });
    api.state.expenses.push(
        {id: 804, amount: 67.94, date: "2026-09-05", category: null, categoryId: null, description: "Lidl",
            invoiceProductDocumentId: 504, hasInvoiceAttachment: false},
        {id: 805, amount: 9.99, date: "2026-09-04", category: "Bebidas", categoryId: 21, description: LONG_DESCRIPTION,
            invoiceProductDocumentId: null, hasInvoiceAttachment: false}
    );
}

const expenseRow = (page, id) => page.locator(`#expensesTableBody tr[data-record-id="${id}"]`);
const SUMMARY = "Transporte / Combustível, Eletrónica e eletrodomésticos / Acessórios eletrónicos +2 more";
const ALL_CATEGORIES = "Transporte / Combustível, Eletrónica e eletrodomésticos / Acessórios eletrónicos, "
    + "Supermercado / Frutas e legumes, Supermercado / Bebidas";

test.describe("expenses table layout", () => {
    test.beforeEach(async ({page, api}) => {
        addExpenses(api);
        await page.goto("/expenses");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(2);
    });

    test("an invoice expense shows its two largest categories and how many more", async ({page}) => {
        await expect(expenseRow(page, 804).locator("td").nth(1)).toHaveText(SUMMARY);
    });

    test("hovering the categories of an invoice expense shows them all, largest first", async ({page}) => {
        await expect(expenseRow(page, 804).locator("td").nth(1)).toHaveAttribute("title", ALL_CATEGORIES);
    });

    test("the table stays inside its panel", async ({page}) => {
        const overflow = await page.locator("#expensesTableBody").evaluate(body => {
            const scroll = body.closest(".table-scroll");
            return scroll.scrollWidth - scroll.clientWidth;
        });

        expect(overflow).toBeLessThanOrEqual(0);
    });

    test("Edit and Delete stay side by side", async ({page}) => {
        // Side by side: Delete starts to the right of where Edit ends, on every row.
        const sideBySide = await page.locator("#expensesTableBody .actions-column").evaluateAll(cells => cells.map(cell => {
            const [edit, remove] = [...cell.querySelectorAll("button")].map(button => button.getBoundingClientRect());
            return remove.left >= edit.right;
        }));

        expect(sideBySide).toEqual([true, true]);
    });

    test("editing an invoice expense shows the same category summary", async ({page}) => {
        await page.locator('#expensesTableBody [data-record-edit][data-record-id="804"]').click();

        await expect(page.locator("#expensesTableBody tr.is-editing .record-category-from-items")).toHaveText(SUMMARY);
    });
});

test("the dashboard transactions table shows the same category summary", async ({page, api}) => {
    addExpenses(api);
    await page.goto("/dashboard");

    await expect(page.locator("#transactionsTableBody tr").filter({hasText: "Lidl"}).locator("td").nth(2)).toHaveText(SUMMARY);
});

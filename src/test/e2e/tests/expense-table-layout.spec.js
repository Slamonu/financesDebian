const {test, expect} = require("../support/test");

// Issue #93: an expense created from a purchase invoice with items in many categories, or a long description,
// must not stretch the table past its panel (that pushed Description, Amount and Edit/Delete off-screen and
// stacked Edit over Delete). Long text wraps onto several lines instead. Purchase invoice 504 has 12 items in
// 12 categories (like a big supermarket receipt); expense 804 comes from it, plain expense 805 has a long description.

const LONG_DESCRIPTION = "Compra mensal no hipermercado com produtos de limpeza, higiene, mercearia e congelados ".repeat(3).trim();
const EXTRA_SUBCATEGORIES = ["Padaria", "Mercearia", "Laticínios", "Congelados", "Snacks", "Carne e peixe", "Casa e limpeza", "Higiene"];

function addExpenses(api) {
    // Eight more Supermercado subcategories, each with one catalog product (ids 61-68, products 201-208).
    EXTRA_SUBCATEGORIES.forEach((name, index) => {
        api.state.categories.push({id: 61 + index, name, type: "EXPENSE", parentCategoryId: 6});
        api.state.products.push({id: 201 + index, name: `Produto ${name}`, categoryId: 61 + index, unitId: 1,
            defaultUnitPrice: null, notes: null, purchases: []});
    });
    const line = (id, productId, name, totalPrice) =>
        ({id, productId, name, quantity: 1, unit: "un.", unitPrice: totalPrice, discountAmount: null, totalPrice, notes: null});
    api.state.invoiceDocuments.push({
        id: 504,
        originalFilename: "talao-mercadona.pdf",
        contentType: "application/pdf",
        sizeBytes: 1024,
        uploadedAt: "2026-09-05T10:00:00Z",
        vendorId: 10,
        vendorName: "Mercadona Paços de Ferreira",
        purchaseDate: "2026-09-05",
        productCount: 12,
        products: [
            line(9011, 102, "Água 1 L", 0.50),
            line(9012, 101, "Banana", 2.45),
            line(9013, 105, "Cabo coaxial de antena", 14.99),
            line(9014, 103, "Gasolina 95", 50.00),
            ...EXTRA_SUBCATEGORIES.map((name, index) => line(9015 + index, 201 + index, `Produto ${name}`, 1 + index / 10))
        ]
    });
    api.state.expenses.push(
        {id: 804, amount: 80.74, date: "2026-09-05", category: null, categoryId: null, description: "Mercadona",
            invoiceProductDocumentId: 504, hasInvoiceAttachment: false},
        {id: 805, amount: 9.99, date: "2026-09-04", category: "Bebidas", categoryId: 21, description: LONG_DESCRIPTION,
            invoiceProductDocumentId: null, hasInvoiceAttachment: false}
    );
}

const expenseRow = (page, id) => page.locator(`#expensesTableBody tr[data-record-id="${id}"]`);
// Largest subtotal first: Gasolina 50, Cabo 14.99, Banana 2.45, then the extras from 1.7 down to 1.0, then Água 0.50.
const ALL_CATEGORIES = [
    "Transporte / Combustível",
    "Eletrónica e eletrodomésticos / Acessórios eletrónicos",
    "Supermercado / Frutas e legumes",
    ...[...EXTRA_SUBCATEGORIES].reverse().map(name => `Supermercado / ${name}`),
    "Supermercado / Bebidas"
].join(", ");

/** How far a table sticks out of its scroll box, in pixels (0 when it fits). */
function overflow(page, tableBodyId) {
    return page.locator(`#${tableBodyId}`).evaluate(body => {
        const scroll = body.closest(".table-scroll");
        return Math.max(0, scroll.scrollWidth - scroll.clientWidth);
    });
}

test.describe("expenses table layout", () => {
    test.beforeEach(async ({page, api}) => {
        addExpenses(api);
        await page.goto("/expenses");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(2);
    });

    test("an invoice expense shows all of its categories, largest subtotal first", async ({page}) => {
        await expect(expenseRow(page, 804).locator("td").nth(1)).toHaveText(ALL_CATEGORIES);
    });

    test("long categories and descriptions wrap, so the table stays inside its panel", async ({page}) => {
        expect(await overflow(page, "expensesTableBody")).toBe(0);
    });

    test("Edit and Delete stay side by side", async ({page}) => {
        // Side by side: Delete starts to the right of where Edit ends, on every row.
        const sideBySide = await page.locator("#expensesTableBody .actions-column").evaluateAll(cells => cells.map(cell => {
            const [edit, remove] = [...cell.querySelectorAll("button")].map(button => button.getBoundingClientRect());
            return remove.left >= edit.right;
        }));

        expect(sideBySide).toEqual([true, true]);
    });
});

test("the dashboard transactions table stays inside its panel", async ({page, api}) => {
    addExpenses(api);
    await page.goto("/dashboard");
    await expect(page.locator("#transactionsTableBody tr").filter({hasText: "Mercadona"})).toHaveCount(1);

    expect(await overflow(page, "transactionsTableBody")).toBe(0);
});

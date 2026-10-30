const {test, expect, multipartFields, MINIMAL_PDF} = require("../support/test");

const productRows = page => page.locator("#invoiceProductRows .invoice-product-row");
const field = (row, name) => row.locator(`[data-product-field="${name}"]`);

async function fillLine(row, {name, quantity, unit, unitPrice, discountAmount}) {
    if (name) await field(row, "name").fill(name);
    if (unit) await field(row, "unit").selectOption({label: unit});
    await field(row, "quantity").fill(String(quantity));
    await field(row, "unitPrice").fill(String(unitPrice));
    if (discountAmount != null) await field(row, "discountAmount").fill(String(discountAmount));
}

test.beforeEach(async ({page}) => {
    await page.goto("/invoice-products");
    await expect(productRows(page)).toHaveCount(1);
});

test("line total is quantity x unit price minus discount, rounded to the cent", async ({page}) => {
    const first = productRows(page).first();

    await fillLine(first, {quantity: "30.94", unitPrice: "1.9392"});
    await expect(field(first, "totalPrice")).toHaveValue("60.00"); // 59.998848

    await field(first, "discountAmount").fill("0.50");
    await expect(field(first, "totalPrice")).toHaveValue("59.50");

    await page.locator("#addInvoiceProductRow").click();
    const second = productRows(page).nth(1);
    await fillLine(second, {quantity: "2.5", unitPrice: "1.005"});
    await expect(field(second, "totalPrice")).toHaveValue("2.51"); // 2.5125
});

test("a discount larger than the line amount blocks saving", async ({page, api}) => {
    await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
    await page.locator("#invoiceProductVendor").selectOption("20");
    await page.locator("#invoiceProductPurchaseDate").fill("2026-02-15");
    await fillLine(productRows(page).first(), {name: "Agenda 2026", unit: "un.", quantity: "1", unitPrice: "1.00", discountAmount: "1.01"});

    await page.locator('#invoiceProductRowsForm [type="submit"]').click();

    await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-error/);
    expect(api.requestsTo("POST", "/api/invoice-products")).toHaveLength(0);
});

test("saving uploads the file with vendor, purchase date and calculated lines", async ({page, api}) => {
    await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
    await page.locator("#invoiceProductVendor").selectOption("10");
    await page.locator("#invoiceProductPurchaseDate").fill("2026-03-01");
    await fillLine(productRows(page).first(), {name: "Banana", unit: "kg", quantity: "1.9", unitPrice: "1.29"});

    await page.locator('#invoiceProductRowsForm [type="submit"]').click();

    await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
    await expect(page.locator("#invoiceProductsTableBody [data-preview-document]")).toHaveCount(2);
    const [upload] = api.requestsTo("POST", "/api/invoice-products");
    const fields = multipartFields(upload.raw);
    expect(fields.vendorId).toBe("10");
    expect(fields.purchaseDate).toBe("2026-03-01");
    expect(JSON.parse(fields.products)).toEqual([
        expect.objectContaining({name: "Banana", quantity: 1.9, unit: "kg", unitPrice: 1.29, totalPrice: 2.45})
    ]);
});

test("vendor and purchase date are required before uploading", async ({page, api}) => {
    await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
    await fillLine(productRows(page).first(), {name: "Banana", unit: "kg", quantity: "1", unitPrice: "1.29"});

    await page.locator('#invoiceProductRowsForm [type="submit"]').click();

    await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-error/);
    expect(api.requestsTo("POST", "/api/invoice-products")).toHaveLength(0);
});

// Regression: a parameter named `document` shadowed window.document and the saved list never rendered.
test("saved purchase invoices are listed and can be previewed", async ({page}) => {
    const savedRows = page.locator("#invoiceProductsTableBody tr").filter({has: page.locator("[data-preview-document]")});

    await expect(savedRows).toHaveCount(1);
    await expect(savedRows.first()).toContainText("talao-mercadona.pdf");
    await expect(savedRows.first()).toContainText("Mercadona Paços de Ferreira");
    await expect(savedRows.first()).toContainText("2026-03-01");

    await savedRows.first().locator("[data-preview-document]").click();

    await expect(page.locator("#invoiceProductDetailPanel")).toBeVisible();
    await expect(page.locator("#invoiceProductDetailRows")).toContainText("Banana");
    await expect(page.locator("#invoiceProductSavedPreview iframe")).toHaveCount(1);
});

test("lines that are not linked to the catalog are marked in the details", async ({page, api}) => {
    api.state.invoiceDocuments[0].products[0].productId = null;
    await page.reload();

    await page.locator("[data-preview-document]").first().click();

    await expect(page.locator("#invoiceProductDetailRows")).toContainText("not in catalog");
});

test("deleting a saved purchase invoice asks for confirmation", async ({page, api}) => {
    page.once("dialog", dialog => dialog.accept());
    await page.locator("[data-delete-document]").first().click();

    await expect.poll(() => api.requestsTo("DELETE", "/api/invoice-products/501").length).toBe(1);
    await expect(page.locator("#invoiceProductsTableBody [data-preview-document]")).toHaveCount(0);
});

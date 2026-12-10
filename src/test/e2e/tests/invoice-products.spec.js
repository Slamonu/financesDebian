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
    await expect(page.locator("#invoiceProductsTableBody [data-view-document]")).toHaveCount(2);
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
test("saved purchase invoices are listed and can be viewed", async ({page}) => {
    const savedRows = page.locator("#invoiceProductsTableBody tr").filter({has: page.locator("[data-view-document]")});

    await expect(savedRows).toHaveCount(1);
    await expect(savedRows.first()).toContainText("talao-mercadona.pdf");
    await expect(savedRows.first()).toContainText("Mercadona Paços de Ferreira");
    await expect(savedRows.first()).toContainText("2026-03-01");

    await savedRows.first().locator("[data-view-document]").click();

    await expect(page.locator("#invoiceProductViewDialog")).toBeVisible();
    await expect(page.locator("#invoiceProductDetailRows")).toContainText("Banana");
    await expect(page.locator("#invoiceProductSavedPreview iframe")).toHaveCount(1);
});

// Issue #106: a thumbnail per saved invoice, and View opens the invoice in a popup over the page.
test.describe("thumbnails and the View popup", () => {
    test("each saved invoice shows its thumbnail, fetched with the login token", async ({page, api}) => {
        const thumbnail = page.locator('[data-document-thumb="501"] img');
        // Thumbnails load as their rows scroll into view.
        await page.locator('[data-document-thumb="501"]').scrollIntoViewIfNeeded();

        await expect(thumbnail).toHaveAttribute("src", /^blob:/);
        expect(api.requestsTo("GET", "/api/invoice-products/501/thumbnail")).toHaveLength(1);
    });

    test("an invoice without a thumbnail shows a file icon instead", async ({page, api}) => {
        api.state.invoiceDocuments[0].hasThumbnail = false;
        await page.reload();
        await page.locator('[data-document-thumb="501"]').scrollIntoViewIfNeeded();

        await expect(page.locator('[data-document-thumb="501"]')).toHaveClass(/is-missing/);
        await expect(page.locator('[data-document-thumb="501"] img')).toHaveCount(0);
    });

    test("the button is named View", async ({page}) => {
        await expect(page.locator('[data-view-document="501"]')).toHaveText("View");
    });

    test("clicking the thumbnail opens View too", async ({page}) => {
        await page.locator('[data-document-thumb="501"]').click();

        await expect(page.locator("#invoiceProductViewDialog")).toBeVisible();
    });

    test("the popup names the invoice and links to its file in a new tab", async ({page}) => {
        await page.locator('[data-view-document="501"]').click();

        await expect(page.locator("#invoiceProductDetailTitle")).toHaveText("talao-mercadona.pdf");
        await expect(page.locator("#invoiceProductDetailSummary")).toContainText("Mercadona Paços de Ferreira");
        await expect(page.locator('#invoiceProductViewDialog a[target="_blank"]')).toHaveText("Open in new tab");
    });

    test("Close, Escape and a click outside close the popup", async ({page}) => {
        const dialog = page.locator("#invoiceProductViewDialog");

        await page.locator('[data-view-document="501"]').click();
        await page.locator("#invoiceProductViewDialog [data-close-view]").click();
        await expect(dialog).toBeHidden();

        await page.locator('[data-view-document="501"]').click();
        await page.keyboard.press("Escape");
        await expect(dialog).toBeHidden();

        await page.locator('[data-view-document="501"]').click();
        await page.mouse.click(5, 5);
        await expect(dialog).toBeHidden();
    });
});

test("lines that are not linked to the catalog are marked in the details", async ({page, api}) => {
    api.state.invoiceDocuments[0].products[0].productId = null;
    await page.reload();

    await page.locator("[data-view-document]").first().click();

    await expect(page.locator("#invoiceProductDetailRows")).toContainText("not in catalog");
});

test("deleting a saved purchase invoice asks for confirmation", async ({page, api}) => {
    page.once("dialog", dialog => dialog.accept());
    await page.locator("[data-delete-document]").first().click();

    await expect.poll(() => api.requestsTo("DELETE", "/api/invoice-products/501").length).toBe(1);
    await expect(page.locator("#invoiceProductsTableBody [data-view-document]")).toHaveCount(0);
});

// Issue #17: the same invoice can't be saved twice as a purchase invoice. The import draft fills in the ATCUD and
// says when the file or its ATCUD matches a saved purchase invoice; the ATCUD is sent with the upload.
test.describe("duplicate purchase invoices", () => {
    function importDraft(overrides) {
        return {
            originalFilename: "talao.pdf", contentType: "application/pdf", sourceType: "PDF_TEXT",
            merchant: "Mercadona", merchantNif: null, invoiceNumber: "FS 1/2", invoiceDate: "2026-11-30",
            currency: "EUR", total: 12.3, taxes: [], lineItems: [], reviewRequired: false, reviewReasons: [],
            validationMessages: [], warnings: [], overallConfidence: 0.9, rawOcrText: "",
            atcud: null, duplicateOf: null,
            ...overrides
        };
    }

    async function extractDraft(page, draft) {
        await page.route("**/api/invoices/import-draft", route => route.fulfill({
            status: 200, contentType: "application/json", body: JSON.stringify(draft)
        }));
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#extractInvoiceImportDraft").click();
    }

    async function saveBanana(page, atcud) {
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await page.locator("#invoiceProductPurchaseDate").fill("2026-03-01");
        if (atcud !== undefined) {
            await page.locator("#invoiceProductAtcud").fill(atcud);
        }
        await fillLine(productRows(page).first(), {name: "Banana", unit: "kg", quantity: "1.9", unitPrice: "1.29"});
        await page.locator('#invoiceProductRowsForm [type="submit"]').click();
        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
    }

    test("the import draft fills in the ATCUD", async ({page}) => {
        await extractDraft(page, importDraft({atcud: "JFBTXRKS-77"}));

        await expect(page.locator("#invoiceProductAtcud")).toHaveValue("JFBTXRKS-77");
    });

    test("the import draft says when the same file was already saved", async ({page}) => {
        await extractDraft(page, importDraft({
            duplicateOf: {documentId: 5, vendorName: "Mercadona Paços de Ferreira", purchaseDate: "2026-11-30", reason: "SAME_FILE"}
        }));

        await expect(page.locator("#invoiceProductsStatus"))
            .toHaveText("This file was already saved as a purchase invoice: Mercadona Paços de Ferreira, 2026-11-30.");
        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-error/);
    });

    test("the import draft says when an invoice with the same ATCUD was already saved", async ({page}) => {
        await extractDraft(page, importDraft({
            atcud: "JFBTXRKS-77",
            duplicateOf: {documentId: 5, vendorName: null, purchaseDate: null, reason: "SAME_ATCUD"}
        }));

        await expect(page.locator("#invoiceProductsStatus"))
            .toHaveText("A purchase invoice with this ATCUD was already saved: #5.");
    });

    test("the duplicate warning is also listed with the draft warnings", async ({page}) => {
        await extractDraft(page, importDraft({
            duplicateOf: {documentId: 5, vendorName: "Mercadona", purchaseDate: "2026-11-30", reason: "SAME_FILE"}
        }));

        await expect(page.locator("#invoiceImportDraftWarnings li").first())
            .toHaveText("This file was already saved as a purchase invoice: Mercadona, 2026-11-30.");
    });

    test("saving sends the ATCUD", async ({page, api}) => {
        await saveBanana(page, "JFBTXRKS-77");

        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        expect(multipartFields(upload.raw).atcud).toBe("JFBTXRKS-77");
    });

    test("saving without an ATCUD sends none", async ({page, api}) => {
        await saveBanana(page);

        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        expect(multipartFields(upload.raw).atcud).toBeUndefined();
    });

    test("the ATCUD is cleared after saving", async ({page}) => {
        await saveBanana(page, "JFBTXRKS-77");

        await expect(page.locator("#invoiceProductAtcud")).toHaveValue("");
    });
});

// Issue #107: the saved purchase invoices are paginated like Expenses and Incomes.
test.describe("pagination of saved invoices", () => {
    const savedRows = page => page.locator("#invoiceProductsTableBody tr[data-document-id]");
    const pageInfo = page => page.locator('[data-page-info-for="invoiceProductsTableBody"]');

    function addSavedInvoices(api, count) {
        for (let index = 0; index < count; index++) {
            api.state.invoiceDocuments.push({
                id: 600 + index,
                originalFilename: `talao-${index + 1}.pdf`,
                contentType: "application/pdf",
                sizeBytes: 1000,
                uploadedAt: "2026-02-01T10:00:00Z",
                vendorId: 10,
                vendorName: "Mercadona Paços de Ferreira",
                purchaseDate: "2026-02-01",
                productCount: 1,
                products: [{id: 9100 + index, productId: 101, name: "Banana", quantity: 1, unit: "kg", unitPrice: 1.29,
                    discountAmount: null, totalPrice: 1.29, notes: null}]
            });
        }
    }

    test("ten saved invoices are shown per page by default", async ({page, api}) => {
        addSavedInvoices(api, 14);
        await page.reload();

        await expect(savedRows(page)).toHaveCount(10);
        await expect(pageInfo(page)).toHaveText("Showing 1-10 of 15");
    });

    test("Next and Previous move between pages", async ({page, api}) => {
        addSavedInvoices(api, 14);
        await page.reload();

        await page.locator('[data-page-next-for="invoiceProductsTableBody"]').click();
        await expect(savedRows(page)).toHaveCount(5);
        await expect(pageInfo(page)).toHaveText("Showing 11-15 of 15");
        await expect(page.locator('[data-page-next-for="invoiceProductsTableBody"]')).toBeDisabled();

        await page.locator('[data-page-prev-for="invoiceProductsTableBody"]').click();
        await expect(savedRows(page)).toHaveCount(10);
        await expect(page.locator('[data-page-prev-for="invoiceProductsTableBody"]')).toBeDisabled();
    });

    test("Rows changes how many are shown", async ({page, api}) => {
        addSavedInvoices(api, 14);
        await page.reload();

        await page.locator('[data-page-size-for="invoiceProductsTableBody"]').selectOption("20");

        await expect(savedRows(page)).toHaveCount(15);
    });

    test("a saved invoice opens on the page that holds it, highlighted", async ({page, api}) => {
        addSavedInvoices(api, 14);
        await page.reload();
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await page.locator("#invoiceProductPurchaseDate").fill("2026-03-01");
        await fillLine(productRows(page).first(), {name: "Banana", unit: "kg", quantity: "1", unitPrice: "1.29"});

        await page.locator('#invoiceProductRowsForm [type="submit"]').click();

        // The mock lists a new invoice last, so it is on page 2 here.
        await expect(pageInfo(page)).toHaveText("Showing 11-16 of 16");
        await expect(page.locator('#invoiceProductsTableBody tr[data-document-id="1000"]')).toHaveClass(/is-new/);
    });

    test("deleting the only invoice on the last page goes back a page", async ({page, api}) => {
        addSavedInvoices(api, 10);
        await page.reload();
        await page.locator('[data-page-next-for="invoiceProductsTableBody"]').click();
        await expect(savedRows(page)).toHaveCount(1);

        page.once("dialog", dialog => dialog.accept());
        await savedRows(page).first().locator("[data-delete-document]").click();

        await expect(pageInfo(page)).toHaveText("Showing 1-10 of 10");
        await expect(savedRows(page)).toHaveCount(10);
    });
});

// Issue #108: one compact row per saved invoice; its items expand in a row under it.
test.describe("compact rows", () => {
    const toggle = page => page.locator('[data-items-toggle="501"]');
    const items = page => page.locator('[data-items-detail-for="501"]');

    test("the row shows a summary of the items instead of every line", async ({page}) => {
        await expect(toggle(page)).toHaveText("1 item · €2.45");
        await expect(page.locator('tr[data-document-id="501"] .invoice-product-mini-list')).toHaveCount(0);
        await expect(items(page)).toBeHidden();
    });

    test("an invoice with several items counts them all", async ({page, api}) => {
        api.state.invoiceDocuments[0].products.push(
            {id: 9002, productId: 102, name: "Água 1,5L", quantity: 2, unit: "un.", unitPrice: 0.45, discountAmount: 0.10, totalPrice: 0.80, notes: null}
        );
        await page.reload();

        await expect(toggle(page)).toHaveText("2 items · €3.25");
    });

    test("the summary expands every line and collapses them again", async ({page}) => {
        await toggle(page).click();

        await expect(items(page)).toBeVisible();
        await expect(toggle(page)).toHaveAttribute("aria-expanded", "true");
        await expect(items(page).locator("tbody tr")).toHaveCount(1);
        await expect(items(page).locator("tbody tr").first()).toContainText("Banana");
        await expect(items(page).locator("tbody tr").first()).toContainText("1.9 kg");
        await expect(items(page).locator("tbody tr").first()).toContainText("€2.45");

        await toggle(page).click();
        await expect(items(page)).toBeHidden();
        await expect(toggle(page)).toHaveAttribute("aria-expanded", "false");
    });

    test("an expanded item not linked to the catalog is marked", async ({page, api}) => {
        api.state.invoiceDocuments[0].products[0].productId = null;
        await page.reload();

        await toggle(page).click();

        await expect(items(page)).toContainText("not in catalog");
    });
});

// Issue #110: the lines are checked against the invoice total before saving.
test.describe("invoice total", () => {
    const summary = page => page.locator("#invoiceTotalCheckSummary");
    const accept = page => page.locator("#invoiceTotalAcceptMismatch");
    const note = page => page.locator("#invoiceTotalMismatchNote");

    async function fillInvoice(page, invoiceTotal) {
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await page.locator("#invoiceProductPurchaseDate").fill("2026-03-01");
        if (invoiceTotal !== undefined) {
            await page.locator("#invoiceProductInvoiceTotal").fill(invoiceTotal);
        }
        await fillLine(productRows(page).first(), {name: "Banana", unit: "kg", quantity: "1.9", unitPrice: "1.29"}); // 2.45
    }

    const save = page => page.locator('#invoiceProductRowsForm [type="submit"]').click();

    test("the import draft fills in the invoice total", async ({page}) => {
        await page.route("**/api/invoices/import-draft", route => route.fulfill({
            status: 200, contentType: "application/json", body: JSON.stringify({
                originalFilename: "talao.pdf", contentType: "application/pdf", sourceType: "OCR", merchant: "Mercadona",
                invoiceDate: "2025-08-31", currency: "EUR", total: 19.54, taxes: [], lineItems: [], reviewRequired: true,
                reviewReasons: [], validationMessages: [], warnings: [], overallConfidence: 0.5, rawOcrText: "",
                atcud: null, duplicateOf: null
            })
        }));
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#extractInvoiceImportDraft").click();

        await expect(page.locator("#invoiceProductInvoiceTotal")).toHaveValue("19.54");
    });

    test("the check is hidden without an invoice total", async ({page}) => {
        await fillInvoice(page);

        await expect(page.locator("#invoiceTotalCheck")).toBeHidden();
    });

    test("the check shows the lines, the invoice total and the difference", async ({page}) => {
        await fillInvoice(page, "3.00");

        await expect(summary(page)).toHaveText("Lines: €2.45 · Invoice total: €3.00 · Difference: €0.55");
    });

    test("lines that add up don't ask for a confirmation", async ({page}) => {
        await fillInvoice(page, "2.45");

        await expect(accept(page)).toBeHidden();
    });

    test("lines that don't add up ask to confirm the difference", async ({page}) => {
        await fillInvoice(page, "3.00");

        await expect(accept(page)).toBeVisible();
    });

    test("the check follows the lines as they change", async ({page}) => {
        await fillInvoice(page, "3.00");
        await field(productRows(page).first(), "unitPrice").fill("1.58"); // 1.9 x 1.58 = 3.00

        await expect(accept(page)).toBeHidden();
    });

    test("a difference that isn't confirmed blocks saving", async ({page, api}) => {
        await fillInvoice(page, "3.00");
        await save(page);

        await expect(page.locator("#invoiceProductsStatus"))
            .toHaveText("The lines add up to €2.45, but the invoice total is €3.00. Fix the lines, or confirm the difference and say why.");
        expect(api.requestsTo("POST", "/api/invoice-products")).toHaveLength(0);
    });

    test("a confirmed difference needs a note before saving", async ({page, api}) => {
        await fillInvoice(page, "3.00");
        await accept(page).check();
        await save(page);

        await expect(page.locator("#invoiceProductsStatus")).toHaveText("Say why the lines don't add up to the invoice total.");
        expect(api.requestsTo("POST", "/api/invoice-products")).toHaveLength(0);
    });

    test("saving sends the invoice total", async ({page, api}) => {
        await fillInvoice(page, "2.45");
        await save(page);

        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        expect(multipartFields(upload.raw).invoiceTotal).toBe("2.45");
    });

    test("saving a confirmed difference sends the confirmation and its note", async ({page, api}) => {
        await fillInvoice(page, "3.00");
        await accept(page).check();
        await note(page).fill("Bag charge not listed");
        await save(page);

        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        const fields = multipartFields(upload.raw);
        expect([fields.acceptTotalMismatch, fields.totalMismatchNote]).toEqual(["true", "Bag charge not listed"]);
    });

    test("saving without an invoice total sends none", async ({page, api}) => {
        await fillInvoice(page);
        await save(page);

        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        expect(multipartFields(upload.raw).invoiceTotal).toBeUndefined();
    });

    test("the invoice total, confirmation and note are cleared after saving", async ({page}) => {
        await fillInvoice(page, "3.00");
        await accept(page).check();
        await note(page).fill("Bag charge not listed");
        await save(page);
        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);

        await expect(page.locator("#invoiceProductInvoiceTotal")).toHaveValue("");
        await expect(page.locator("#invoiceTotalCheck")).toBeHidden();
    });
});

// Issue #111: a line read before at the same vendor is filled in with the product it was linked to.
test.describe("product links per vendor", () => {
    const draftLine = (productName, finalAmount) => ({
        sourceId: productName, productName, quantity: 1, unit: "un.", unitPrice: finalAmount, finalAmount,
        confidence: 0.9, needsReview: false, reviewReasons: []
    });

    async function extractDraft(page, lineItems) {
        await page.route("**/api/invoices/import-draft", route => route.fulfill({
            status: 200, contentType: "application/json", body: JSON.stringify({
                originalFilename: "talao.pdf", contentType: "application/pdf", sourceType: "OCR",
                merchant: "Mercadona", merchantNif: null, invoiceDate: "2025-08-31", currency: "EUR", total: null,
                taxes: [], lineItems, reviewRequired: false, reviewReasons: [], validationMessages: [], warnings: [],
                overallConfidence: 0.9, rawOcrText: "", atcud: null, duplicateOf: null
            })
        }));
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#extractInvoiceImportDraft").click();
        await expect(page.locator("#invoiceImportDraftPanel")).toBeVisible();
    }

    /** Answers the link lookup for a vendor with the given links, and records the texts asked about. */
    async function links(page, vendorId, found) {
        const asked = [];
        await page.route(`**/api/vendors/${vendorId}/product-links**`, route => {
            const names = new URL(route.request().url()).searchParams.getAll("names");
            asked.push(...names);
            return route.fulfill({
                status: 200, contentType: "application/json",
                body: JSON.stringify(names.filter(name => found[name]).map(name => ({sourceName: name, ...found[name]})))
            });
        });
        return asked;
    }

    const useDraft = page => page.locator("#applyInvoiceImportDraft").click();

    test("applying the draft fills in the product linked before at the chosen vendor", async ({page}) => {
        await links(page, 10, {"1 BATATA FRITA LIGHT": {productId: 101, productName: "Banana"}});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await extractDraft(page, [draftLine("1 BATATA FRITA LIGHT", 1.15)]);
        await useDraft(page);

        await expect(field(productRows(page).first(), "name")).toHaveValue("Banana");
    });

    test("a line filled in from a link says so", async ({page}) => {
        await links(page, 10, {"1 BATATA FRITA LIGHT": {productId: 101, productName: "Banana"}});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await extractDraft(page, [draftLine("1 BATATA FRITA LIGHT", 1.15)]);
        await useDraft(page);

        await expect(productRows(page).first().locator("[data-linked-hint]")).toHaveText("Linked before: 1 BATATA FRITA LIGHT");
    });

    test("the lookup asks about every line read from the invoice", async ({page}) => {
        const asked = await links(page, 10, {});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await extractDraft(page, [draftLine("1 BATATA FRITA LIGHT", 1.15), draftLine("1 PANADOS FRANGO", 4.07)]);
        await useDraft(page);

        await expect.poll(() => asked).toEqual(["1 BATATA FRITA LIGHT", "1 PANADOS FRANGO"]);
    });

    test("a line without a link keeps the text read", async ({page}) => {
        await links(page, 10, {});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await extractDraft(page, [draftLine("1 PANADOS FRANGO", 4.07)]);
        await useDraft(page);

        await expect(productRows(page).first().locator("[data-linked-hint]")).toHaveCount(0);
        await expect(field(productRows(page).first(), "name")).toHaveValue("1 PANADOS FRANGO");
    });

    test("choosing the vendor after applying the draft fills in its links", async ({page}) => {
        await links(page, 20, {"1 BATATA FRITA LIGHT": {productId: 101, productName: "Banana"}});
        await extractDraft(page, [draftLine("1 BATATA FRITA LIGHT", 1.15)]);
        await useDraft(page);
        await page.locator("#invoiceProductVendor").selectOption("20");

        await expect(field(productRows(page).first(), "name")).toHaveValue("Banana");
    });

    test("a line you already renamed is not overwritten", async ({page}) => {
        await links(page, 20, {"1 BATATA FRITA LIGHT": {productId: 101, productName: "Banana"}});
        await extractDraft(page, [draftLine("1 BATATA FRITA LIGHT", 1.15)]);
        await useDraft(page);
        await field(productRows(page).first(), "name").fill("Batatas fritas");
        await page.locator("#invoiceProductVendor").selectOption("20");

        await expect(field(productRows(page).first(), "name")).toHaveValue("Batatas fritas");
    });

    test("saving sends the text read for each draft line", async ({page, api}) => {
        await links(page, 10, {"1 BATATA FRITA LIGHT": {productId: 101, productName: "Banana"}});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await extractDraft(page, [draftLine("1 BATATA FRITA LIGHT", 1.15)]);
        await useDraft(page);
        await expect(field(productRows(page).first(), "name")).toHaveValue("Banana");
        await page.locator('#invoiceProductRowsForm [type="submit"]').click();

        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        expect(JSON.parse(multipartFields(upload.raw).products)[0].sourceName).toBe("1 BATATA FRITA LIGHT");
    });

    test("a line added by hand sends no text read", async ({page, api}) => {
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await page.locator("#invoiceProductPurchaseDate").fill("2026-03-01");
        await fillLine(productRows(page).first(), {name: "Banana", unit: "kg", quantity: "1.9", unitPrice: "1.29"});
        await page.locator('#invoiceProductRowsForm [type="submit"]').click();

        await expect(page.locator("#invoiceProductsStatus")).toHaveClass(/is-success/);
        const [upload] = api.requestsTo("POST", "/api/invoice-products");
        expect(JSON.parse(multipartFields(upload.raw).products)[0].sourceName).toBeUndefined();
    });
});

test("a photo taken with the camera becomes the invoice's file (#113)", async ({page}) => {
    await page.locator("#invoiceProductPhoto").setInputFiles({name: "talao.jpg", mimeType: "image/jpeg", buffer: Buffer.from([0xff, 0xd8, 0xff, 0xd9])});

    await expect.poll(() => page.locator("#invoiceProductFile").evaluate(input => input.files[0] && input.files[0].name)).toBe("talao.jpg");
});

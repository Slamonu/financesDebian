// #117: a receipt read on the AI Invoice Reader is fixed and saved in Invoice products.
const {test, expect, multipartFields, MINIMAL_PDF} = require("../support/test");

const productRows = page => page.locator("#invoiceProductRows .invoice-product-row");
const field = (row, name) => row.locator(`[data-product-field="${name}"]`);

/** What /api/invoices/process answers for a receipt read badly: wrong total, problems found. */
const PROCESSED = {
    status: "MANUAL_REVIEW",
    draft: {
        merchantName: {value: "McDonald's", confidence: "HIGH", sources: ["OCR"]},
        total: {value: "0.96", confidence: "MEDIUM", sources: ["OCR"]},
        lineItems: [],
        sourceText: "TOTAL 32.20"
    },
    validation: {
        decision: "MANUAL_REVIEW",
        passedChecks: ["Merchant identity has evidence."],
        issues: [{severity: "ERROR", code: "PAID_TOTAL", message: "Paid amount does not reconcile with total."}]
    },
    fiscal: {qrStatus: "NOT_FOUND"}
};

/** What /api/invoices/import-draft answers for the same receipt. */
function importDraft(overrides) {
    return {
        originalFilename: "talao.pdf", contentType: "application/pdf", sourceType: "OCR", merchant: "Mercearia Nova",
        merchantNif: null, invoiceDate: null, currency: "EUR", total: null, taxTotal: null, taxes: [],
        lineItems: [
            {lineNumber: 1, productName: "M CBO", quantity: 2, unitPrice: 5.62, finalAmount: 11.24, reviewRequired: false},
            {lineNumber: 2, productName: "Zero Mn", quantity: 2, unitPrice: 1.28, finalAmount: 2.56, reviewRequired: false}
        ],
        reviewRequired: true, reviewReasons: [], validationMessages: [], warnings: [], overallConfidence: 0.4,
        rawOcrText: "", atcud: null, duplicateOf: null,
        ...overrides
    };
}

async function readReceipt(page) {
    await page.route("**/api/invoices/process", route => route.fulfill({
        status: 200, contentType: "application/json", body: JSON.stringify(PROCESSED)
    }));
    await page.goto("/ai/invoice-reader");
    await page.locator("#aiInvoiceImage").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
    await page.locator("#aiInvoiceAnalyzeButton").click();
}

async function fixAndSave(page, draft) {
    await page.route("**/api/invoices/import-draft", route => route.fulfill({
        status: 200, contentType: "application/json", body: JSON.stringify(draft)
    }));
    await readReceipt(page);
    await page.locator("#aiInvoiceFixAndSave").click();
    await page.waitForURL("**/invoice-products");
}

test("the reader offers Fix and save once a receipt is read", async ({page}) => {
    await readReceipt(page);

    await expect(page.locator("#aiInvoiceFixAndSave")).toBeVisible();
});

test("the reader says what is wrong when the receipt has problems", async ({page}) => {
    await readReceipt(page);

    await expect(page.locator("#aiInvoiceFixHint")).toHaveText(
            "Some values are missing or don't add up. Fix them and save the receipt in Invoice products.");
});

test("Fix and save opens Invoice products with the same receipt", async ({page}) => {
    await fixAndSave(page, importDraft());

    await expect.poll(() => page.locator("#invoiceProductFile").evaluate(input => input.files[0] && input.files[0].name)).toBe("talao.pdf");
});

test("the handed-over receipt is read into the draft", async ({page}) => {
    await fixAndSave(page, importDraft());

    await expect(page.locator("#invoiceImportDraftPanel")).toBeVisible();
});

test("the lines read from the handed-over receipt are filled in, ready to fix", async ({page}) => {
    await fixAndSave(page, importDraft());

    await expect(productRows(page)).toHaveCount(2);
});

test("the address bar no longer says where the receipt came from", async ({page}) => {
    await fixAndSave(page, importDraft());

    await expect(page).toHaveURL(/\/invoice-products$/);
});

test("the receipt is handed over only once", async ({page}) => {
    await fixAndSave(page, importDraft());
    await page.goto("/invoice-products?from=reader");

    await expect(page.locator("#invoiceProductsStatus")).toHaveText(
            "The receipt couldn't be brought over from the Invoice Reader: choose it again.");
});

test.describe("fields the receipt didn't give", () => {
    const hint = (page, id) => page.locator(`#${id}Missing`);

    test("the purchase date is marked", async ({page}) => {
        await fixAndSave(page, importDraft());

        await expect(hint(page, "invoiceProductPurchaseDate")).toHaveText("Not read from the receipt: fill it in.");
    });

    test("the invoice total is marked", async ({page}) => {
        await fixAndSave(page, importDraft());

        await expect(hint(page, "invoiceProductInvoiceTotal")).toBeVisible();
    });

    test("the VAT total is marked", async ({page}) => {
        await fixAndSave(page, importDraft());

        await expect(hint(page, "invoiceProductVatTotal")).toBeVisible();
    });

    test("the vendor is marked", async ({page}) => {
        await fixAndSave(page, importDraft());

        await expect(hint(page, "invoiceProductVendor")).toBeVisible();
    });

    test("a field the receipt gave is not marked", async ({page}) => {
        await fixAndSave(page, importDraft({invoiceDate: "2026-12-08"}));

        await expect(hint(page, "invoiceProductPurchaseDate")).toHaveCount(0);
    });

    test("a marked field is no longer marked once filled in", async ({page}) => {
        await fixAndSave(page, importDraft());
        await page.locator("#invoiceProductInvoiceTotal").fill("32.20");

        await expect(hint(page, "invoiceProductInvoiceTotal")).toBeHidden();
    });

    test("the marks go when another file is chosen", async ({page}) => {
        await fixAndSave(page, importDraft());
        await page.locator("#invoiceProductFile").setInputFiles({name: "outro.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});

        await expect(hint(page, "invoiceProductPurchaseDate")).toBeHidden();
    });

    test("an unknown vendor's NIF and name open the new-vendor form", async ({page}) => {
        await fixAndSave(page, importDraft({merchantNif: "510204546"}));

        await expect(page.locator("#quickVendorNif")).toHaveValue("510204546");
    });

    test("the new-vendor form takes the vendor's name from the receipt", async ({page}) => {
        await fixAndSave(page, importDraft({merchantNif: "510204546"}));

        await expect(page.locator("#quickVendorName")).toHaveValue("Mercearia Nova");
    });
});

test.describe("VAT total", () => {
    test("the import draft fills in the VAT total", async ({page}) => {
        await fixAndSave(page, importDraft({total: 32.20, taxTotal: 4.08}));

        await expect(page.locator("#invoiceProductVatTotal")).toHaveValue("4.08");
    });

    test("saving sends the VAT total", async ({page, api}) => {
        await page.goto("/invoice-products");
        await page.locator("#invoiceProductFile").setInputFiles({name: "talao.pdf", mimeType: "application/pdf", buffer: MINIMAL_PDF});
        await page.locator("#invoiceProductVendor").selectOption("10");
        await page.locator("#invoiceProductPurchaseDate").fill("2026-12-08");
        await page.locator("#invoiceProductVatTotal").fill("0.28");
        const row = productRows(page).first();
        await field(row, "name").fill("Banana");
        await field(row, "unit").selectOption({label: "kg"});
        await field(row, "quantity").fill("1");
        await field(row, "unitPrice").fill("1.20");
        await page.locator('#invoiceProductRowsForm [type="submit"]').click();

        await expect.poll(() => api.requestsTo("POST", "/api/invoice-products").map(request => multipartFields(request.raw || "").vatTotal))
                .toEqual(["0.28"]);
    });
});

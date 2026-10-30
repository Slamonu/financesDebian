const {test, expect} = require("../support/test");

const row = (page, id) => page.locator(`#vendorsTableBody tr[data-vendor-id="${id}"]`);

test.beforeEach(async ({page}) => {
    await page.goto("/vendors");
    await expect(page.locator("#vendorsTableBody tr[data-vendor-id]")).toHaveCount(3);
});

test("vendors are shown read-only, with a dash for missing details", async ({page}) => {
    await expect(page.locator("#vendorsTableBody input")).toHaveCount(0);
    await expect(row(page, 10)).toContainText("514038942");
    await expect(row(page, 30).locator("td").nth(2)).toHaveText("—");
    await expect(page.locator("#vendorFormPanel")).toBeHidden();
});

test("Edit, then Enter saves the trimmed values", async ({page, api}) => {
    await row(page, 20).locator("[data-vendor-edit-start]").click();
    await expect(row(page, 20).locator('[data-vendor-edit="name"]')).toBeFocused();
    await expect(row(page, 20).locator("input")).toHaveCount(3);

    await row(page, 20).locator('[data-vendor-edit="location"]').fill("  Penafiel centro  ");
    await row(page, 20).locator('[data-vendor-edit="location"]').press("Enter");

    await expect(row(page, 20).locator("input")).toHaveCount(0);
    await expect(row(page, 20)).toContainText("Penafiel centro");
    expect(api.requestsTo("PUT", "/api/vendors/20")[0].body)
        .toEqual({name: "Lidl Penafiel", nif: "503340855", location: "Penafiel centro"});
});

test("Cancel restores the row without saving", async ({page, api}) => {
    await row(page, 10).locator("[data-vendor-edit-start]").click();
    await row(page, 10).locator('[data-vendor-edit="name"]').fill("Something else");
    await row(page, 10).locator("[data-vendor-cancel]").click();

    await expect(row(page, 10)).toContainText("Mercadona Paços de Ferreira");
    expect(api.requestsTo("PUT", "/api/vendors/")).toHaveLength(0);
});

test("vendors with purchase invoices cannot be deleted; others ask for confirmation", async ({page, api}) => {
    await expect(row(page, 10).locator("[data-vendor-delete]")).toBeDisabled();

    page.once("dialog", dialog => dialog.accept());
    await row(page, 20).locator("[data-vendor-delete]").click();

    await expect(row(page, 20)).toHaveCount(0);
    expect(api.requestsTo("DELETE", "/api/vendors/20")).toHaveLength(1);
});

test("a new vendor is created from the hidden form", async ({page, api}) => {
    await page.locator("#toggleVendorForm").click();
    await page.locator("#vendorName").fill("Continente Ferrara Plaza");
    await page.locator("#vendorNif").fill("PT 501 591 109");
    await page.locator('#vendorForm [type="submit"]').click();

    await expect(page.locator("#vendorFormPanel")).toBeHidden();
    await expect(page.locator("#vendorsTableBody tr[data-vendor-id]")).toHaveCount(4);
    expect(api.requestsTo("POST", "/api/vendors")[0].body).toMatchObject({name: "Continente Ferrara Plaza", nif: "PT 501 591 109"});
});

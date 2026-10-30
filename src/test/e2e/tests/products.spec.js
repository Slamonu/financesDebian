const {test, expect} = require("../support/test");

const rows = page => page.locator("#productsTableBody tr[data-product-id]");
const row = (page, id) => page.locator(`#productsTableBody tr[data-product-id="${id}"]`);
const names = page => page.locator("#productsTableBody tr[data-product-id] td:first-child").allInnerTexts();

test.beforeEach(async ({page, api}) => {
    await page.goto("/products");
    await expect(rows(page)).toHaveCount(api.state.products.length);
});

test("rows are read-only until Edit is clicked, and only that row becomes editable", async ({page}) => {
    await expect(page.locator("#productsTableBody input, #productsTableBody select")).toHaveCount(0);

    await row(page, 101).locator("[data-product-edit-start]").click();

    await expect(row(page, 101).locator('[data-product-edit="name"]')).toHaveValue("Banana");
    await expect(row(page, 102).locator("input")).toHaveCount(0);

    await row(page, 101).locator("[data-product-edit-cancel]").click();
    await expect(page.locator("#productsTableBody input")).toHaveCount(0);
});

test("the new product form stays hidden until New product is clicked", async ({page, api}) => {
    await expect(page.locator("#productFormPanel")).toBeHidden();

    await page.locator("#toggleProductForm").click();
    await expect(page.locator("#productFormPanel")).toBeVisible();
    await expect(page.locator("#productName")).toBeFocused();

    await page.locator("#productName").fill("Pêra rocha");
    await page.locator("#productCategoryPicker .category-picker-toggle").click();
    await page.locator(".category-picker-search").fill("frutas");
    await page.locator(".category-picker-search").press("Enter");
    await page.locator("#productUnitSelect").selectOption({label: "kg"});
    await page.locator("#productDefaultUnitPrice").fill("1.99");
    await page.locator('#productForm [type="submit"]').click();

    await expect(page.locator("#productFormPanel")).toBeHidden();
    await expect(row(page, 1000)).toContainText("Pêra rocha");
    expect(api.requestsTo("POST", "/api/products")[0].body).toMatchObject({
        name: "Pêra rocha", categoryId: 20, unitId: 2, defaultUnitPrice: 1.99
    });
});

test("sorting by price keeps products without a price last in both directions", async ({page}) => {
    const price = page.locator('[data-sort-key="price"]');

    await price.click();
    expect(await names(page)).toEqual(["Água 1 L", "Banana", "Gasolina 95", "Cabo coaxial de antena", "Romã"]);
    await expect(page.locator('[data-sort-column="price"]')).toHaveAttribute("aria-sort", "ascending");

    await price.click();
    expect(await names(page)).toEqual(["Cabo coaxial de antena", "Gasolina 95", "Banana", "Água 1 L", "Romã"]);
    await expect(page.locator('[data-sort-column="price"]')).toHaveAttribute("aria-sort", "descending");
});

test("sorting by name (the default, accents ignored) and by vendor", async ({page}) => {
    expect(await names(page)).toEqual(["Água 1 L", "Banana", "Cabo coaxial de antena", "Gasolina 95", "Romã"]);
    await page.locator('[data-sort-key="name"]').click();
    expect(await names(page)).toEqual(["Romã", "Gasolina 95", "Cabo coaxial de antena", "Banana", "Água 1 L"]);

    // Vendor = vendor of the latest purchase; never-bought products go last.
    await page.locator('[data-sort-key="vendor"]').click();
    const sorted = await names(page);
    expect(sorted.slice(0, 3)).toEqual(["Água 1 L", "Banana", "Gasolina 95"]);
    expect(sorted.slice(3).sort()).toEqual(["Cabo coaxial de antena", "Romã"]);
});

test("search ignores accents and combines with the vendor and unit filters", async ({page}) => {
    await page.locator("#productSearchQuery").fill("agua");
    expect(await names(page)).toEqual(["Água 1 L"]);

    await page.locator("#productSearchQuery").fill("");
    await page.locator("#productFilterVendorSelect").selectOption("20");
    expect((await names(page)).sort()).toEqual(["Banana", "Água 1 L"].sort());

    await page.locator("#productFilterUnitSelect").selectOption("2");
    expect(await names(page)).toEqual(["Banana"]);

    await page.locator("#clearProductSearch").click();
    await expect(rows(page)).toHaveCount(5);
});

test("filtering by a category also matches its subcategories' products", async ({page}) => {
    await page.locator("#productFilterCategoryPicker .category-picker-toggle").click();
    await page.locator(".category-picker-search").fill("combust");
    await page.locator(".category-picker-search").press("Enter");

    expect(await names(page)).toEqual(["Gasolina 95"]);
});

test("Bought at lists each vendor with the price paid per unit", async ({page}) => {
    const boughtAt = row(page, 101).locator(".product-bought-at-cell li");

    await expect(boughtAt).toHaveCount(2);
    await expect(boughtAt.nth(0)).toContainText("Mercadona Paços de Ferreira");
    await expect(boughtAt.nth(0)).toContainText("1.29");
    await expect(boughtAt.nth(0)).toContainText("2 purchases");
    // Lidl line had a discount: price paid 1.4833 is shown with 3 decimals and the shelf price in the tooltip.
    await expect(boughtAt.nth(1)).toContainText("1.483");
    await expect(boughtAt.nth(1)).toHaveAttribute("title", /1\.65/);
    await expect(row(page, 104).locator(".product-bought-at-cell")).toContainText("Not bought yet");
});

test("saving an edited row sends the new price and keeps the stored notes", async ({page, api}) => {
    await row(page, 101).locator("[data-product-edit-start]").click();
    await row(page, 101).locator('[data-product-edit="defaultUnitPrice"]').fill("1.35");
    await row(page, 101).locator("[data-product-save]").click();

    await expect(row(page, 101).locator("input")).toHaveCount(0);
    await expect(row(page, 101)).toContainText("1.35");
    const [update] = api.requestsTo("PUT", "/api/products/101");
    expect(update.body).toMatchObject({name: "Banana", categoryId: 20, unitId: 2, defaultUnitPrice: 1.35, notes: "Madeira"});
});

test("Enter in the category picker search chooses the category without saving the row", async ({page, api}) => {
    await row(page, 101).locator("[data-product-edit-start]").click();
    await row(page, 101).locator(".category-picker-toggle").click();
    await page.locator(".category-picker-search").fill("bebidas");
    await page.locator(".category-picker-search").press("Enter");

    expect(api.requestsTo("PUT", "/api/products/")).toHaveLength(0);
    await expect(row(page, 101)).toHaveClass(/is-editing/);
    await expect(row(page, 101).locator(".category-picker-toggle")).toContainText("Bebidas");

    await row(page, 101).locator('[data-product-edit="name"]').press("Enter");
    await expect.poll(() => api.requestsTo("PUT", "/api/products/101").length).toBe(1);
    expect(api.requestsTo("PUT", "/api/products/101")[0].body.categoryId).toBe(21);
});

test("Escape cancels editing without sending anything", async ({page, api}) => {
    await row(page, 102).locator("[data-product-edit-start]").click();
    await row(page, 102).locator('[data-product-edit="name"]').fill("Água com gás");
    await row(page, 102).locator('[data-product-edit="name"]').press("Escape");

    await expect(row(page, 102)).toContainText("Água 1 L");
    await expect(row(page, 102).locator("input")).toHaveCount(0);
    expect(api.requestsTo("PUT", "/api/products/")).toHaveLength(0);
});

test("deleting a product asks for confirmation", async ({page, api}) => {
    page.once("dialog", dialog => dialog.dismiss());
    await row(page, 105).locator("[data-product-delete]").click();
    expect(api.requestsTo("DELETE", "/api/products/")).toHaveLength(0);

    page.once("dialog", dialog => dialog.accept());
    await row(page, 105).locator("[data-product-delete]").click();
    await expect(row(page, 105)).toHaveCount(0);
    expect(api.requestsTo("DELETE", "/api/products/105")).toHaveLength(1);
});

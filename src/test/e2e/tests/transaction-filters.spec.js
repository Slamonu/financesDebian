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

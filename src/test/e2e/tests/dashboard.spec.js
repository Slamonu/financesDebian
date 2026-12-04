const {test, expect} = require("../support/test");

// Dashboard Financial Overview chart.
// Issue #91: its filters redraw the chart as soon as one changes; there is no Apply filters button.

function addTransactions(api) {
    api.state.expenses.push(
        {id: 701, amount: 50.00, date: "2025-03-01", category: "Bebidas", categoryId: 21, description: "Café",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false},
        {id: 702, amount: 100.00, date: "2026-08-10", category: "Combustível", categoryId: 30, description: "Gasolina",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false},
        {id: 703, amount: 5692.66, date: "2026-09-15", category: "Frutas e legumes", categoryId: 20, description: "Mercado",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false}
    );
    api.state.profits.push(
        {id: 601, amount: 1000.00, date: "2025-06-01", category: "Subsídio de alimentação", categoryId: 11, description: "Junho"},
        {id: 602, amount: 1400.00, date: "2026-09-30", category: "Subsídio de alimentação", categoryId: 11, description: "Setembro"}
    );
}

/** The periods (x-axis labels) the overview chart currently shows. */
function chartLabels(page) {
    return page.evaluate(() => {
        const canvas = document.querySelector("#financeChart canvas");
        const chart = canvas ? window.Chart.getChart(canvas) : null;
        return chart ? [...chart.data.labels] : [];
    });
}

const ALL_MONTHS = ["2025-03", "2025-06", "2026-08", "2026-09"];

test.describe("overview chart filters apply on change", () => {
    test.beforeEach(async ({page, api}) => {
        addTransactions(api);
        await page.goto("/dashboard");
        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });

    test("there is no Apply filters button, only Clear", async ({page}) => {
        await expect(page.locator('#financeChartFilters [type="submit"]')).toHaveCount(0);
        await expect(page.locator('#financeChartFilters [type="reset"]')).toBeVisible();
    });

    test("typing a year redraws the chart for that year", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartYear").fill("2025");

        await expect.poll(() => chartLabels(page)).toEqual([
            "2025-01", "2025-02", "2025-03", "2025-04", "2025-05", "2025-06",
            "2025-07", "2025-08", "2025-09", "2025-10", "2025-11", "2025-12"
        ]);
    });

    test("a year that isn't complete yet doesn't change the chart", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartYear").fill("202");

        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });

    test("choosing a month of a year redraws the chart for that month", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartYear").fill("2026");
        await page.locator("#financeChartMonth").fill("September");

        await expect.poll(() => chartLabels(page)).toEqual(["2026-09"]);
    });

    test("changing the beginning and end dates redraws the chart", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartDateFrom").fill("2026-08-01");
        await page.locator("#financeChartDateTo").fill("2026-09-30");

        await expect.poll(() => chartLabels(page)).toEqual(["2026-08", "2026-09"]);
    });

    test("Clear shows all data again", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartYear").fill("2025");
        await expect.poll(() => chartLabels(page)).toHaveLength(12);

        await page.locator('#financeChartFilters [type="reset"]').click();

        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });
});

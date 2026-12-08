const {test, expect} = require("../support/test");

// Dashboard Financial Overview chart.
// Issue #91: its filters redraw the chart as soon as one changes; there is no Apply filters button.
// Its filters are never disabled: the field you touch decides what the chart shows.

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
        // The chart opens on the current year (All data is unticked then); Clear shows every year.
        await expect(page.locator("#financeChartYear")).not.toHaveValue("");
        await page.locator('#financeChartFilters [type="reset"]').click();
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

    test("every filter is available while All data is ticked", async ({page}) => {
        await expect(page.locator("#financeChartAllData")).toBeChecked();
        for (const id of ["#financeChartYear", "#financeChartMonth", "#financeChartDateFrom", "#financeChartDateTo"]) {
            await expect(page.locator(id)).toBeEnabled();
        }
    });

    test("typing a year while All data is ticked unticks it", async ({page}) => {
        await page.locator("#financeChartYear").fill("2025");

        await expect(page.locator("#financeChartAllData")).not.toBeChecked();
    });

    test("filling in a date while the year is set leaves the date filled in", async ({page}) => {
        await page.locator("#financeChartYear").fill("2026");
        await page.locator("#financeChartDateFrom").fill("2026-08-01");

        await expect(page.locator("#financeChartDateFrom")).toHaveValue("2026-08-01");
    });

    test("Clear shows all data again", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartYear").fill("2025");
        await expect.poll(() => chartLabels(page)).toHaveLength(12);

        await page.locator('#financeChartFilters [type="reset"]').click();

        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });
});

// The overview chart opens on the current year; Clear shows every year again.

const MONTHS_OF_2026 = [
    "2026-01", "2026-02", "2026-03", "2026-04", "2026-05", "2026-06",
    "2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12"
];

test.describe("overview chart opens on the current year", () => {
    test.beforeEach(async ({page, api}) => {
        addTransactions(api);
        await page.clock.setFixedTime(new Date("2026-10-15T12:00:00"));
        await page.goto("/dashboard");
        // The Year is filled in before the data arrives (#103); wait for the chart so no test ends while the page
        // is still loading (Chart.js comes from a CDN, and closing a page that is still loading it can hang).
        await expect.poll(() => chartLabels(page)).toEqual(MONTHS_OF_2026);
    });

    test("it shows the months of the current year", async ({page}) => {
        await expect.poll(() => chartLabels(page)).toEqual(MONTHS_OF_2026);
    });

    test("the Year filter holds the current year", async ({page}) => {
        await expect(page.locator("#financeChartYear")).toHaveValue("2026");
    });

    test("All data starts unticked", async ({page}) => {
        await expect(page.locator("#financeChartAllData")).not.toBeChecked();
    });

    test("every filter is available while the year is set", async ({page}) => {
        for (const id of ["#financeChartAllData", "#financeChartYear", "#financeChartMonth",
            "#financeChartDateFrom", "#financeChartDateTo"]) {
            await expect(page.locator(id)).toBeEnabled();
        }
    });

    test("ticking All data while the year is set shows every year", async ({page}) => {
        await page.locator("#financeChartAllData").check();

        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });

    test("ticking All data empties the year", async ({page}) => {
        await page.locator("#financeChartAllData").check();

        await expect(page.locator("#financeChartYear")).toHaveValue("");
    });

    test("filling in dates while the year is set redraws the chart for those dates", async ({page}) => {
        await page.locator("#financeChartDateFrom").fill("2026-08-01");
        await page.locator("#financeChartDateTo").fill("2026-09-30");

        await expect.poll(() => chartLabels(page)).toEqual(["2026-08", "2026-09"]);
    });

    test("filling in a date empties the year", async ({page}) => {
        await page.locator("#financeChartDateFrom").fill("2026-08-01");

        await expect(page.locator("#financeChartYear")).toHaveValue("");
    });

    test("Clear shows every year", async ({page}) => {
        await expect.poll(() => chartLabels(page)).toEqual(MONTHS_OF_2026);

        await page.locator('#financeChartFilters [type="reset"]').click();

        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });
});

// Records whose category (or its parent) is marked "Leave out of charts" are not drawn in the charts,
// but they still count in the savings total, so the balance stays right.

/** The periods (x-axis labels) of any dashboard chart. */
function labelsOf(page, containerId) {
    return page.evaluate(id => {
        const canvas = document.querySelector(`#${id} canvas`);
        const chart = canvas ? window.Chart.getChart(canvas) : null;
        return chart ? [...chart.data.labels] : [];
    }, containerId);
}

// Issue #103: on the dashboard the chart data can be loaded twice (finance-charts.js itself, and again from
// finance-records.js once the records are loaded, if finance-charts.js is there by then), and either load can
// finish first.

/** Holds every GET /api/expenses until `release()` is called. */
async function holdExpenseLoads(page) {
    let release;
    const released = new Promise(resolve => {
        release = resolve;
    });
    await page.route("**/api/expenses", async route => {
        if (route.request().method() === "GET") {
            await released;
        }
        return route.fallback();
    });
    return {release};
}

test.describe("the dashboard while its data loads", () => {
    test.beforeEach(async ({page, api}) => {
        addTransactions(api);
        await page.clock.setFixedTime(new Date("2026-10-15T12:00:00"));
    });

    test("All data ticked before the data arrives stays ticked", async ({page}) => {
        const loads = await holdExpenseLoads(page);
        await page.goto("/dashboard");
        await page.locator("#financeChartAllData").check();

        loads.release();

        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });

    test("a later load with the same records keeps the chart's canvas", async ({page}) => {
        await page.goto("/dashboard");
        await expect.poll(() => chartLabels(page)).toEqual(MONTHS_OF_2026);
        const canvas = await page.locator("#financeChart canvas").elementHandle();

        // What finance-records.js does once the records are loaded; called here so it always comes after the
        // chart is drawn, whenever Chart.js arrived.
        await page.evaluate(() => window.financeCharts.load());

        expect(await canvas.evaluate(element => element.isConnected)).toBe(true);
    });
});

test.describe("categories left out of the charts", () => {
    test.beforeEach(async ({page, api}) => {
        addTransactions(api);
        api.state.categories.push(
            {id: 90, name: "Ajuste de saldo", type: "EXPENSE", parentCategoryId: null, excludedFromCharts: true},
            {id: 91, name: "Ajuste antigo", type: "EXPENSE", parentCategoryId: 90}
        );
        api.state.expenses.push(
            {id: 704, amount: 50000.00, date: "2024-01-10", category: "Ajuste de saldo", categoryId: 90,
                description: "Ajuste de saldo", invoiceProductDocumentId: null, hasInvoiceAttachment: false},
            {id: 705, amount: 100.00, date: "2024-02-10", category: "Ajuste antigo", categoryId: 91,
                description: "Ajuste antigo", invoiceProductDocumentId: null, hasInvoiceAttachment: false}
        );
        await page.goto("/dashboard");
        await expect(page.locator("#financeChartYear")).not.toHaveValue("");
        await page.locator('#financeChartFilters [type="reset"]').click();
    });

    test("the overview chart doesn't draw them", async ({page}) => {
        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });

    test("the expenses-per-month chart doesn't draw them", async ({page}) => {
        await expect.poll(() => labelsOf(page, "monthlyExpenseChart")).toEqual(ALL_MONTHS);
    });

    test("the savings-per-month chart doesn't draw them", async ({page}) => {
        await expect.poll(() => labelsOf(page, "savingsChart")).toEqual(ALL_MONTHS);
    });

    test("the savings total still counts them", async ({page}) => {
        // 2 400.00 income - (5 842.66 + 50 000.00 + 100.00) expenses
        await expect(page.locator("#dailySavingsSummary")).toContainText("53,542.66");
    });
});

// Issue #92: clicking a bar opens the Expenses or Incomes behind it, filtered to that bar's period.
// The Expenses and Incomes date filters are exclusive (Date after / Date before), so September 2026 is
// dateFrom=2026-08-31 and dateTo=2026-10-01.

const INCOME = 0;
const EXPENSE = 1;

/** Where a bar of a chart is, from Chart.js itself, relative to its canvas. */
function barPosition(page, containerId, datasetIndex, label) {
    return page.locator(`#${containerId} canvas`).evaluate((canvas, [datasetIndex, label]) => {
        const chart = window.Chart.getChart(canvas);
        const element = chart.getDatasetMeta(datasetIndex).data[chart.data.labels.indexOf(label)];
        const bar = element.getProps(["x", "y", "base"], true); // final position, not mid-animation
        return {x: Math.round(bar.x), y: Math.round((bar.y + bar.base) / 2)};
    }, [datasetIndex, label]);
}

async function clickBar(page, containerId, datasetIndex, label) {
    const position = await barPosition(page, containerId, datasetIndex, label);
    await page.locator(`#${containerId} canvas`).click({position});
}

async function shownIds(page, tableBodyId) {
    const ids = await page.locator(`#${tableBodyId} tr[data-record-id]`)
        .evaluateAll(rows => rows.map(row => Number(row.dataset.recordId)));
    return ids.sort((first, second) => first - second);
}

test.describe("clicking a bar opens the transactions behind it", () => {
    test.beforeEach(async ({page, api}) => {
        addTransactions(api);
        await page.goto("/dashboard");
        // The chart opens on the current year (All data is unticked then); Clear shows every year.
        await expect(page.locator("#financeChartYear")).not.toHaveValue("");
        await page.locator('#financeChartFilters [type="reset"]').click();
        await expect.poll(() => chartLabels(page)).toEqual(ALL_MONTHS);
    });

    test("an expense bar opens that month's expenses", async ({page}) => {
        await clickBar(page, "financeChart", EXPENSE, "2026-09");

        await expect(page).toHaveURL(/\/expenses\?dateFrom=2026-08-31&dateTo=2026-10-01$/);
        await expect(page.locator("#expenseDateFrom")).toHaveValue("2026-08-31");
        await expect(page.locator("#expenseDateTo")).toHaveValue("2026-10-01");
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([703]);
    });

    test("an income bar opens that month's incomes", async ({page}) => {
        await clickBar(page, "financeChart", INCOME, "2026-09");

        await expect(page).toHaveURL(/\/incomes\?dateFrom=2026-08-31&dateTo=2026-10-01$/);
        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([602]);
    });

    test("seen by year, a bar opens that year", async ({page}) => {
        await page.locator("#financeChartGroupBy").selectOption("year");
        await expect.poll(() => chartLabels(page)).toEqual(["2025", "2026"]);

        await clickBar(page, "financeChart", EXPENSE, "2025");

        await expect(page).toHaveURL(/\/expenses\?dateFrom=2024-12-31&dateTo=2026-01-01$/);
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701]);
    });

    test("seen by day, a bar opens that day", async ({page}) => {
        await page.locator("#financeChartGroupBy").selectOption("day");
        await expect.poll(() => chartLabels(page)).toContain("2026-08-10");

        await clickBar(page, "financeChart", EXPENSE, "2026-08-10");

        await expect(page).toHaveURL(/\/expenses\?dateFrom=2026-08-09&dateTo=2026-08-11$/);
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);
    });

    test("the chart's own date range narrows the period", async ({page}) => {
        await page.locator("#financeChartAllData").uncheck();
        await page.locator("#financeChartDateFrom").fill("2026-09-10");
        await page.locator("#financeChartDateTo").fill("2026-09-20");
        await expect.poll(() => chartLabels(page)).toEqual(["2026-09"]);

        await clickBar(page, "financeChart", EXPENSE, "2026-09");

        await expect(page).toHaveURL(/\/expenses\?dateFrom=2026-09-09&dateTo=2026-09-21$/);
    });

    test("a bar with no amount does nothing", async ({page}) => {
        await clickBar(page, "financeChart", EXPENSE, "2025-06");
        await page.waitForTimeout(500);

        await expect(page).toHaveURL(/\/dashboard$/);
    });

    test("the pointer shows over a bar", async ({page}) => {
        const position = await barPosition(page, "financeChart", EXPENSE, "2026-09");
        await page.locator("#financeChart canvas").hover({position});

        await expect(page.locator("#financeChart canvas")).toHaveCSS("cursor", "pointer");
    });

    test("a bar of the Expenses per month chart opens that month's expenses", async ({page}) => {
        await clickBar(page, "monthlyExpenseChart", 0, "2026-08");

        await expect(page).toHaveURL(/\/expenses\?dateFrom=2026-07-31&dateTo=2026-09-01$/);
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);
    });

    test("a bar of the Income per month chart opens that month's incomes", async ({page}) => {
        await clickBar(page, "monthlyIncomeChart", 0, "2025-06");

        await expect(page).toHaveURL(/\/incomes\?dateFrom=2025-05-31&dateTo=2025-07-01$/);
        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([601]);
    });
});

test.describe("filters in the address", () => {
    test.beforeEach(async ({api}) => {
        addTransactions(api);
    });

    test("the Expenses page fills its filters from the address", async ({page}) => {
        await page.goto("/expenses?dateFrom=2026-01-01&searchQuery=mercado");

        await expect(page.locator("#expenseDateFrom")).toHaveValue("2026-01-01");
        await expect(page.locator("#expenseSearchQuery")).toHaveValue("mercado");
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([703]);
    });

    test("the Incomes page fills its filters from the address", async ({page}) => {
        await page.goto("/incomes?dateTo=2026-01-01");

        await expect(page.locator("#profitDateTo")).toHaveValue("2026-01-01");
        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([601]);
    });

    test("a category in the address chooses it in the filter", async ({page}) => {
        await page.goto("/expenses?categoryFilter=3");

        await expect(page.locator("#expenseFilterCategorySelect")).toHaveValue("3");
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);
    });
});

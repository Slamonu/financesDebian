(function () {
    const i18n = window.financeI18n || {messages: {}};
    const messages = i18n.messages || {};
    let chart;
    let savingsChart;
    let monthlyIncomeChart;
    let monthlyExpenseChart;
    let financeData = [];
    let chartFiltersInitialized = false;

    async function load() {
        const financeContainer = document.getElementById("financeChart");
        const savingsContainer = document.getElementById("savingsChart");
        const monthlyIncomeContainer = document.getElementById("monthlyIncomeChart");
        const monthlyExpenseContainer = document.getElementById("monthlyExpenseChart");
        if ((!financeContainer && !savingsContainer && !monthlyIncomeContainer && !monthlyExpenseContainer)
            || !window.financeAuth
            || !window.financeAuth.getToken()) {
            return;
        }

        initChartFilters();
        const [expensesResponse, profitsResponse] = await Promise.all([
            fetch("/api/expenses", {
                headers: {
                    "Authorization": `Bearer ${window.financeAuth.getToken()}`
                }
            }),
            fetch("/api/profits", {
                headers: {
                    "Authorization": `Bearer ${window.financeAuth.getToken()}`
                }
            })
        ]);

        if (expensesResponse.status === 401 || profitsResponse.status === 401) {
            window.financeAuth.handleUnauthorized();
            return;
        }
        if (!expensesResponse.ok || !profitsResponse.ok) {
            showChartError(financeContainer);
            showChartError(savingsContainer);
            showChartError(monthlyIncomeContainer);
            showChartError(monthlyExpenseContainer);
            return;
        }

        const expenses = await expensesResponse.json();
        const profits = await profitsResponse.json();
        financeData = [
            ...expenses.map(expense => ({...expense, financeType: "EXPENSE"})),
            ...profits.map(profit => ({...profit, financeType: "INCOME"}))
        ];

        renderFinanceChart(applyFinanceChartFilters(financeData));
        renderSavingsChart(financeData);
        renderMonthlyTotals(financeData);
    }

    function initChartFilters() {
        if (chartFiltersInitialized) {
            return;
        }

        const filterForm = document.getElementById("financeChartFilters");
        const allDataCheckbox = document.getElementById("financeChartAllData");
        if (!filterForm || !allDataCheckbox) {
            return;
        }

        chartFiltersInitialized = true;
        const groupBySelect = document.getElementById("financeChartGroupBy");
        if (groupBySelect) {
            groupBySelect.addEventListener("change", () => {
                renderFinanceChart(applyFinanceChartFilters(financeData));
            });
        }
        allDataCheckbox.addEventListener("change", () => {
            if (allDataCheckbox.checked) {
                clearYearMonthFields();
                clearDateFields();
            }
            syncChartFilterState();
            renderFinanceChart(applyFinanceChartFilters(financeData));
        });
        ["financeChartYear", "financeChartMonth"].forEach(elementId => {
            const element = document.getElementById(elementId);
            if (element) {
                element.addEventListener("input", () => {
                    if (hasYearMonthFilter()) {
                        allDataCheckbox.checked = false;
                        clearDateFields();
                    }
                    syncChartFilterState();
                });
            }
        });
        ["financeChartDateFrom", "financeChartDateTo"].forEach(elementId => {
            const element = document.getElementById(elementId);
            if (element) {
                element.addEventListener("input", () => {
                    if (hasDateFilter()) {
                        allDataCheckbox.checked = false;
                        clearYearMonthFields();
                    }
                    syncChartFilterState();
                });
            }
        });
        filterForm.addEventListener("submit", event => {
            event.preventDefault();
            renderFinanceChart(applyFinanceChartFilters(financeData));
        });
        filterForm.addEventListener("reset", () => {
            setTimeout(() => {
                syncChartFilterState();
                renderFinanceChart(applyFinanceChartFilters(financeData));
            });
        });
        syncChartFilterState();
    }

    function renderFinanceChart(financeData) {
        const container = document.getElementById("financeChart");
        if (!container) {
            return;
        }

        container.innerHTML = "";
        const groupBy = selectedChartGroupBy();
        const range = selectedChartDateRange();
        const aggregated = aggregateByPeriod(financeData, groupBy);
        const recordLabels = Object.keys(aggregated).sort();

        if (!recordLabels.length) {
            destroyFinanceChart();
            container.innerHTML = `<p class="empty-state">${escapeHtml(t("noRecordsYet", "No records yet."))}</p>`;
            return;
        }

        const labels = chartPeriodLabels(recordLabels, range, groupBy);
        const valuesIncome = labels.map(label => aggregated[label] ? aggregated[label].income : 0);
        const valuesExpense = labels.map(label => aggregated[label] ? aggregated[label].expense : 0);
        chart = Utils.drawTwoStackBarChart("financeChart", labels, valuesIncome, valuesExpense, chart, {xAxis: groupBy});
    }

    function applyFinanceChartFilters(data) {
        const range = selectedChartDateRange();
        if (!range.from && !range.to) {
            return data;
        }

        return data.filter(record => {
            const date = String(record.date || "");
            return (!range.from || date >= range.from) && (!range.to || date <= range.to);
        });
    }

    function selectedChartDateRange() {
        const allDataCheckbox = document.getElementById("financeChartAllData");
        if (!allDataCheckbox || allDataCheckbox.checked) {
            return {from: "", to: ""};
        }

        return combineRanges(
            yearMonthRange(valueOf("financeChartYear"), valueOf("financeChartMonth")),
            normalizeRange(valueOf("financeChartDateFrom"), valueOf("financeChartDateTo"))
        );
    }

    function yearMonthRange(yearValue, monthValue) {
        const year = numberOrNull(yearValue);
        const month = numberOrNull(monthValue);
        if (!year) {
            return {from: "", to: ""};
        }

        if (!month) {
            return {
                from: `${year}-01-01`,
                to: `${year}-12-31`
            };
        }

        if (month < 1 || month > 12) {
            return {from: "", to: ""};
        }

        const paddedMonth = String(month).padStart(2, "0");
        return {
            from: `${year}-${paddedMonth}-01`,
            to: formatDate(new Date(year, month, 0))
        };
    }

    function combineRanges(...ranges) {
        const fromDates = ranges.map(range => range.from).filter(Boolean);
        const toDates = ranges.map(range => range.to).filter(Boolean);
        return {
            from: fromDates.sort().pop() || "",
            to: toDates.sort()[0] || ""
        };
    }

    function normalizeRange(from, to) {
        if (from && to && from > to) {
            return {from: to, to: from};
        }
        return {from, to};
    }

    function chartPeriodLabels(recordLabels, range, groupBy) {
        if (groupBy === "day") {
            const daySpan = daysBetween(range.from, range.to);
            if (daySpan !== null && daySpan <= 370) {
                return dateLabelsBetween(range.from, range.to);
            }
            return recordLabels;
        }

        if (groupBy === "month") {
            const monthSpan = monthsBetween(range.from, range.to);
            if (monthSpan !== null && monthSpan <= 60) {
                return monthLabelsBetween(range.from, range.to);
            }
            return recordLabels;
        }

        const yearSpan = yearsBetween(range.from, range.to);
        if (yearSpan !== null && yearSpan <= 30) {
            return yearLabelsBetween(range.from, range.to);
        }
        return recordLabels;
    }

    function dateLabelsBetween(from, to) {
        const labels = [];
        const cursor = parseDate(from);
        const end = parseDate(to);
        if (!cursor || !end) {
            return labels;
        }

        while (cursor <= end) {
            labels.push(formatDate(cursor));
            cursor.setDate(cursor.getDate() + 1);
        }
        return labels;
    }

    function monthLabelsBetween(from, to) {
        const labels = [];
        const cursor = firstDayOfMonth(from);
        const end = firstDayOfMonth(to);
        if (!cursor || !end) {
            return labels;
        }

        while (cursor <= end) {
            labels.push(formatDate(cursor).slice(0, 7));
            cursor.setMonth(cursor.getMonth() + 1);
        }
        return labels;
    }

    function yearLabelsBetween(from, to) {
        const start = parseDate(from);
        const end = parseDate(to);
        if (!start || !end) {
            return [];
        }

        const labels = [];
        for (let year = start.getFullYear(); year <= end.getFullYear(); year += 1) {
            labels.push(String(year));
        }
        return labels;
    }

    function daysBetween(from, to) {
        const start = parseDate(from);
        const end = parseDate(to);
        if (!start || !end) {
            return null;
        }
        return Math.floor((end - start) / 86400000) + 1;
    }

    function monthsBetween(from, to) {
        const start = parseDate(from);
        const end = parseDate(to);
        if (!start || !end) {
            return null;
        }
        return ((end.getFullYear() - start.getFullYear()) * 12) + end.getMonth() - start.getMonth() + 1;
    }

    function yearsBetween(from, to) {
        const start = parseDate(from);
        const end = parseDate(to);
        if (!start || !end) {
            return null;
        }
        return end.getFullYear() - start.getFullYear() + 1;
    }

    function firstDayOfMonth(value) {
        const date = parseDate(value);
        if (!date) {
            return null;
        }
        return new Date(date.getFullYear(), date.getMonth(), 1);
    }

    function syncChartFilterState() {
        const allDataCheckbox = document.getElementById("financeChartAllData");
        const allDataControl = allDataCheckbox ? allDataCheckbox.closest(".chart-check-control") : null;
        const allDataMode = Boolean(allDataCheckbox && allDataCheckbox.checked);
        const yearMonthMode = !allDataMode && hasYearMonthFilter();
        const dateMode = !allDataMode && hasDateFilter();

        setDisabled("financeChartYear", allDataMode || dateMode);
        setDisabled("financeChartMonth", allDataMode || dateMode);
        setDisabled("financeChartDateFrom", allDataMode || yearMonthMode);
        setDisabled("financeChartDateTo", allDataMode || yearMonthMode);

        if (allDataCheckbox) {
            allDataCheckbox.disabled = yearMonthMode || dateMode;
        }
        if (allDataControl) {
            allDataControl.classList.toggle("is-disabled", Boolean(allDataCheckbox && allDataCheckbox.disabled));
        }
    }

    function clearYearMonthFields() {
        setValue("financeChartYear", "");
        setValue("financeChartMonth", "");
    }

    function clearDateFields() {
        setValue("financeChartDateFrom", "");
        setValue("financeChartDateTo", "");
    }

    function hasYearMonthFilter() {
        return Boolean(valueOf("financeChartYear") || valueOf("financeChartMonth"));
    }

    function hasDateFilter() {
        return Boolean(valueOf("financeChartDateFrom") || valueOf("financeChartDateTo"));
    }

    function setDisabled(elementId, disabled) {
        const element = document.getElementById(elementId);
        if (element) {
            element.disabled = disabled;
        }
    }

    function renderSavingsChart(financeData) {
        const container = document.getElementById("savingsChart");
        const summary = document.getElementById("dailySavingsSummary");
        if (!container) {
            return;
        }

        container.innerHTML = "";
        const aggregated = aggregateByMonth(financeData);
        const labels = Object.keys(aggregated).sort();
        const valuesSavings = labels.map(month => aggregated[month].income - aggregated[month].expense);
        const totalSavings = valuesSavings.reduce((total, value) => total + value, 0);

        if (summary) {
            summary.textContent = formatMoney(totalSavings);
            summary.classList.toggle("money-income", totalSavings >= 0);
            summary.classList.toggle("money-expense", totalSavings < 0);
        }

        if (!labels.length) {
            container.innerHTML = `<p class="empty-state">${escapeHtml(t("noRecordsYet", "No records yet."))}</p>`;
            return;
        }

        savingsChart = Utils.drawSavingsBarChart("savingsChart", labels, valuesSavings, savingsChart);
    }

    function renderMonthlyTotals(financeData) {
        const incomeContainer = document.getElementById("monthlyIncomeChart");
        const expenseContainer = document.getElementById("monthlyExpenseChart");
        if (!incomeContainer && !expenseContainer) {
            return;
        }

        const aggregated = aggregateByMonth(financeData);
        const labels = Object.keys(aggregated).sort();

        if (incomeContainer) {
            incomeContainer.innerHTML = "";
            if (!labels.length) {
                incomeContainer.innerHTML = `<p class="empty-state">${escapeHtml(t("noRecordsYet", "No records yet."))}</p>`;
            } else {
                monthlyIncomeChart = Utils.drawMonthlyBarChart(
                    "monthlyIncomeChart",
                    labels,
                    labels.map(month => aggregated[month].income),
                    t("chartMonthlyIncome", "Income per month"),
                    "#047857",
                    monthlyIncomeChart
                );
            }
        }

        if (expenseContainer) {
            expenseContainer.innerHTML = "";
            if (!labels.length) {
                expenseContainer.innerHTML = `<p class="empty-state">${escapeHtml(t("noRecordsYet", "No records yet."))}</p>`;
            } else {
                monthlyExpenseChart = Utils.drawMonthlyBarChart(
                    "monthlyExpenseChart",
                    labels,
                    labels.map(month => aggregated[month].expense),
                    t("chartMonthlyExpense", "Expenses per month"),
                    "#dc2626",
                    monthlyExpenseChart
                );
            }
        }
    }

    function aggregate(data) {
        const aggregated = {};
        data.forEach(finance => {
            if (!aggregated[finance.date]) {
                aggregated[finance.date] = {income: 0, expense: 0};
            }
            if (finance.financeType === "INCOME") {
                aggregated[finance.date].income += Number(finance.amount);
            }
            if (finance.financeType === "EXPENSE") {
                aggregated[finance.date].expense += Number(finance.amount);
            }
        });
        return aggregated;
    }

    function aggregateByPeriod(data, groupBy) {
        if (groupBy === "year") {
            return aggregateByYear(data);
        }
        if (groupBy === "month") {
            return aggregateByMonth(data);
        }
        return aggregate(data);
    }

    function aggregateByMonth(data) {
        const aggregated = {};
        data.forEach(finance => {
            const month = String(finance.date).slice(0, 7);
            if (!aggregated[month]) {
                aggregated[month] = {income: 0, expense: 0};
            }
            if (finance.financeType === "INCOME") {
                aggregated[month].income += Number(finance.amount);
            }
            if (finance.financeType === "EXPENSE") {
                aggregated[month].expense += Number(finance.amount);
            }
        });
        return aggregated;
    }

    function aggregateByYear(data) {
        const aggregated = {};
        data.forEach(finance => {
            const year = String(finance.date).slice(0, 4);
            if (!aggregated[year]) {
                aggregated[year] = {income: 0, expense: 0};
            }
            if (finance.financeType === "INCOME") {
                aggregated[year].income += Number(finance.amount);
            }
            if (finance.financeType === "EXPENSE") {
                aggregated[year].expense += Number(finance.amount);
            }
        });
        return aggregated;
    }

    function showChartError(container) {
        if (container) {
            container.textContent = t("couldNotLoadChart", "Could not load chart.");
        }
    }

    function destroyFinanceChart() {
        if (chart) {
            chart.destroy();
            chart = null;
        }
    }

    function formatMoney(value) {
        return new Intl.NumberFormat(i18n.locale || "en", {
            style: "currency",
            currency: "EUR"
        }).format(Number(value));
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function selectedChartGroupBy() {
        const groupBy = valueOf("financeChartGroupBy");
        return ["year", "month", "day"].includes(groupBy) ? groupBy : "month";
    }

    function valueOf(elementId) {
        const element = document.getElementById(elementId);
        return element ? String(element.value || "").trim() : "";
    }

    function setValue(elementId, value) {
        const element = document.getElementById(elementId);
        if (element) {
            element.value = value;
        }
    }

    function numberOrNull(value) {
        const number = Number(value);
        if (!Number.isInteger(number) || number <= 0) {
            return null;
        }
        return number;
    }

    function parseDate(value) {
        const date = new Date(`${value}T00:00:00`);
        return Number.isNaN(date.getTime()) ? null : date;
    }

    function formatDate(date) {
        const year = date.getFullYear();
        const month = String(date.getMonth() + 1).padStart(2, "0");
        const day = String(date.getDate()).padStart(2, "0");
        return `${year}-${month}-${day}`;
    }

    function escapeHtml(value) {
        return String(value)
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll('"', "&quot;")
            .replaceAll("'", "&#039;");
    }

    window.financeCharts = {load};
    load();
})();

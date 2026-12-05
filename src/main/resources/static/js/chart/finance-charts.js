(function () {
    const i18n = window.financeI18n || {messages: {}};
    const messages = i18n.messages || {};
    let chart;
    let savingsChart;
    let monthlyIncomeChart;
    let monthlyExpenseChart;
    let financeData = [];
    let chartRecords = [];
    let leftOutCategoryIds = new Set();
    let personFilterInitialized = false;
    let chartFiltersInitialized = false;
    let defaultChartYearApplied = false;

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
        const [expensesResponse, profitsResponse, categoriesResponse] = await Promise.all([
            fetch("/api/expenses", {
                headers: {
                    "Authorization": `Bearer ${window.financeAuth.getToken()}`
                }
            }),
            fetch("/api/profits", {
                headers: {
                    "Authorization": `Bearer ${window.financeAuth.getToken()}`
                }
            }),
            fetch("/api/categories", {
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
        // Without the categories the charts can't tell what to leave out, so they draw everything.
        const categories = categoriesResponse.ok ? await categoriesResponse.json() : [];
        chartRecords = [
            ...expenses.map(expense => ({...expense, financeType: "EXPENSE"})),
            ...profits.map(profit => ({...profit, financeType: "INCOME"}))
        ];
        // Records of a category left out of the charts (or of its subcategories) are not drawn,
        // but they still count in the savings total.
        leftOutCategoryIds = categoryIdsLeftOutOfCharts(categories);
        initPersonFilter();
        renderCharts();
    }

    /** Draws every chart from the loaded records of the person chosen in the dashboard Person filter (#94). */
    function renderCharts() {
        const allRecords = recordsOfSelectedPerson(chartRecords);
        financeData = allRecords.filter(record => !leftOutCategoryIds.has(record.categoryId));

        populateYearOptions();
        populateMonthOptions();
        applyDefaultChartYear();
        renderFinanceChart(applyFinanceChartFilters(financeData));
        renderSavingsChart(financeData, allRecords);
        renderMonthlyTotals(financeData);
    }

    function selectedPersonId() {
        const select = document.getElementById("dashboardPersonFilter");
        return select ? select.value : "";
    }

    function recordsOfSelectedPerson(records) {
        const personId = selectedPersonId();
        return personId ? records.filter(record => String(record.personId) === personId) : records;
    }

    function initPersonFilter() {
        const select = document.getElementById("dashboardPersonFilter");
        if (personFilterInitialized || !select) {
            return;
        }
        personFilterInitialized = true;
        select.addEventListener("change", renderCharts);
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
        initChartCombobox("financeChartYear");
        initChartCombobox("financeChartMonth");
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
                    renderFinanceChart(applyFinanceChartFilters(financeData));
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
                    renderFinanceChart(applyFinanceChartFilters(financeData));
                });
            }
        });
        // Every filter redraws the chart as soon as it changes (#91); Enter must not submit the form.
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

    /** Ids of the categories marked "Leave out of charts" and of their subcategories. */
    function categoryIdsLeftOutOfCharts(categories) {
        const flagged = new Set(categories
            .filter(category => category.excludedFromCharts)
            .map(category => category.id));
        categories
            .filter(category => flagged.has(category.parentCategoryId))
            .forEach(category => flagged.add(category.id));
        return flagged;
    }

    /**
     * The overview chart opens on the current year. The value is set as a property, not an
     * attribute, so Clear (a form reset) still goes back to All data.
     */
    function applyDefaultChartYear() {
        if (defaultChartYearApplied) {
            return;
        }

        defaultChartYearApplied = true;
        const allDataCheckbox = document.getElementById("financeChartAllData");
        const yearInput = document.getElementById("financeChartYear");
        if (!allDataCheckbox || !yearInput) {
            return;
        }

        yearInput.value = String(new Date().getFullYear());
        allDataCheckbox.checked = false;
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
        chart = Utils.drawTwoStackBarChart("financeChart", labels, valuesIncome, valuesExpense, chart, {
            xAxis: groupBy,
            // Dataset 0 is income, 1 is expense (#92).
            onBarClick: (datasetIndex, index) => {
                openTransactions(datasetIndex === 0 ? "INCOME" : "EXPENSE", overviewBarRange(labels[index], groupBy));
            }
        });
    }

    function applyFinanceChartFilters(data) {
        const range = selectedChartDateRange();
        const monthOnly = selectedMonthOnly();
        if (!range.from && !range.to) {
            return monthOnly === null
                ? data
                : data.filter(record => monthOfDate(record.date) === monthOnly);
        }

        return data.filter(record => {
            const date = String(record.date || "");
            return (!range.from || date >= range.from)
                && (!range.to || date <= range.to)
                && (monthOnly === null || monthOfDate(record.date) === monthOnly);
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
        const year = fullYearOrNull(yearValue);
        const month = monthOrNull(monthValue);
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

    function selectedMonthOnly() {
        const year = fullYearOrNull(valueOf("financeChartYear"));
        if (year) {
            return null;
        }
        return monthOrNull(valueOf("financeChartMonth"));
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
            const combobox = element.closest("[data-chart-combobox]");
            const toggle = combobox ? combobox.querySelector(".chart-combobox-toggle") : null;
            if (toggle) {
                toggle.disabled = disabled;
            }
            if (disabled) {
                closeCombobox(elementId);
            }
        }
    }

    function renderSavingsChart(financeData, allRecords) {
        const container = document.getElementById("savingsChart");
        const summary = document.getElementById("dailySavingsSummary");
        if (!container) {
            return;
        }

        container.innerHTML = "";
        const aggregated = aggregateByMonth(financeData);
        const labels = Object.keys(aggregated).sort();
        const valuesSavings = labels.map(month => aggregated[month].income - aggregated[month].expense);
        // The total covers every record, including those left out of the charts, so it matches the balance.
        const totalSavings = (allRecords || financeData).reduce((total, record) =>
            total + (record.financeType === "INCOME" ? Number(record.amount) || 0 : -(Number(record.amount) || 0)), 0);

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
                    monthlyIncomeChart,
                    {onBarClick: (datasetIndex, index) => openTransactions("INCOME", periodRange(labels[index], "month"))}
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
                    monthlyExpenseChart,
                    {onBarClick: (datasetIndex, index) => openTransactions("EXPENSE", periodRange(labels[index], "month"))}
                );
            }
        }
    }

    /**
     * The dates behind a bar of the overview chart: its day, month or year, narrowed by the chart's own filters
     * (a date range, or a month without a year while seen by year).
     */
    function overviewBarRange(label, groupBy) {
        let range = periodRange(label, groupBy);
        const monthOnly = selectedMonthOnly();
        if (monthOnly !== null && groupBy === "year") {
            range = periodRange(`${label}-${String(monthOnly).padStart(2, "0")}`, "month");
        }
        return combineRanges(range, selectedChartDateRange());
    }

    /** First and last day (inclusive) of a chart period label: "2026", "2026-09" or "2026-09-15". */
    function periodRange(label, groupBy) {
        if (groupBy === "year") {
            return {from: `${label}-01-01`, to: `${label}-12-31`};
        }
        if (groupBy === "month") {
            const [year, month] = String(label).split("-").map(Number);
            return {from: `${label}-01`, to: formatDate(new Date(year, month, 0))};
        }
        return {from: label, to: label};
    }

    /**
     * Opens Expenses or Incomes filtered to the range (#92). Their date filters are exclusive (Date after /
     * Date before), so they get the day before the first day and the day after the last.
     */
    function openTransactions(financeType, range) {
        const page = financeType === "EXPENSE" ? "/expenses" : "/incomes";
        const parameters = new URLSearchParams({
            dateFrom: shiftDate(range.from, -1),
            dateTo: shiftDate(range.to, 1)
        });
        // The list opens on the same person as the dashboard (#94).
        if (selectedPersonId()) {
            parameters.set("personFilter", selectedPersonId());
        }
        window.location.assign(`${page}?${parameters}`);
    }

    function shiftDate(value, days) {
        const date = parseDate(value);
        date.setDate(date.getDate() + days);
        return formatDate(date);
    }

    function populateYearOptions() {
        const years = [...new Set(financeData
            .map(record => String(record.date || "").slice(0, 4))
            .filter(year => /^\d{4}$/.test(year))
        )].sort((first, second) => Number(second) - Number(first));
        setComboboxOptions("financeChartYear", years.map(year => ({value: year, label: year, search: year})));
    }

    function populateMonthOptions() {
        setComboboxOptions("financeChartMonth", monthNames().map(month => ({
            value: month.longName,
            label: month.longName,
            search: [month.longName, month.shortName, String(month.number), String(month.number).padStart(2, "0")].join(" ")
        })));
    }

    function initChartCombobox(inputId) {
        const input = document.getElementById(inputId);
        const menu = comboboxMenu(inputId);
        if (!input || !menu) {
            return;
        }

        const combobox = input.closest("[data-chart-combobox]");
        const toggle = combobox ? combobox.querySelector(".chart-combobox-toggle") : null;
        input.addEventListener("focus", () => {
            openCombobox(inputId);
        });
        input.addEventListener("input", () => {
            openCombobox(inputId);
        });
        input.addEventListener("keydown", event => {
            handleComboboxKeydown(event, inputId);
        });
        if (toggle) {
            toggle.addEventListener("click", () => {
                if (input.disabled) {
                    return;
                }
                if (menu.hidden) {
                    input.focus();
                    openCombobox(inputId, "");
                } else {
                    closeCombobox(inputId);
                }
            });
        }
        document.addEventListener("click", event => {
            if (!combobox || !combobox.contains(event.target)) {
                closeCombobox(inputId);
            }
        });
    }

    function setComboboxOptions(inputId, options) {
        const menu = comboboxMenu(inputId);
        if (!menu) {
            return;
        }

        menu.innerHTML = "";
        options.forEach(option => {
            const item = document.createElement("li");
            item.textContent = option.label;
            item.dataset.value = option.value;
            item.dataset.search = normalizeText(`${option.label} ${option.search || ""}`);
            item.setAttribute("role", "option");
            item.addEventListener("mousedown", event => {
                event.preventDefault();
            });
            item.addEventListener("click", () => {
                selectComboboxOption(inputId, item);
            });
            menu.appendChild(item);
        });
        filterComboboxOptions(inputId);
    }

    function handleComboboxKeydown(event, inputId) {
        const menu = comboboxMenu(inputId);
        if (!menu) {
            return;
        }

        if (event.key === "Escape") {
            closeCombobox(inputId);
            return;
        }
        if (event.key === "ArrowDown") {
            event.preventDefault();
            if (menu.hidden) {
                openCombobox(inputId);
            }
            moveComboboxSelection(inputId, 1);
            return;
        }
        if (event.key === "ArrowUp") {
            event.preventDefault();
            moveComboboxSelection(inputId, -1);
            return;
        }
        if (event.key === "Enter" && !menu.hidden) {
            const activeItem = menu.querySelector(".is-active");
            if (activeItem) {
                event.preventDefault();
                selectComboboxOption(inputId, activeItem);
            }
        }
    }

    function openCombobox(inputId, filterText = valueOf(inputId)) {
        const input = document.getElementById(inputId);
        const menu = comboboxMenu(inputId);
        if (!input || !menu || input.disabled) {
            return;
        }

        filterComboboxOptions(inputId, filterText);
        menu.hidden = !visibleComboboxItems(menu).length;
        input.setAttribute("aria-expanded", String(!menu.hidden));
    }

    function closeCombobox(inputId) {
        const input = document.getElementById(inputId);
        const menu = comboboxMenu(inputId);
        if (!input || !menu) {
            return;
        }

        menu.hidden = true;
        input.setAttribute("aria-expanded", "false");
    }

    function filterComboboxOptions(inputId, filterText = valueOf(inputId)) {
        const menu = comboboxMenu(inputId);
        if (!menu) {
            return;
        }

        const normalizedFilter = normalizeText(filterText);
        menu.querySelectorAll("li").forEach(item => {
            item.hidden = Boolean(normalizedFilter) && !item.dataset.search.includes(normalizedFilter);
            item.classList.remove("is-active");
        });
        const firstVisible = visibleComboboxItems(menu)[0];
        if (firstVisible) {
            firstVisible.classList.add("is-active");
        }
    }

    function moveComboboxSelection(inputId, direction) {
        const menu = comboboxMenu(inputId);
        if (!menu) {
            return;
        }

        const items = visibleComboboxItems(menu);
        if (!items.length) {
            return;
        }

        const currentIndex = items.findIndex(item => item.classList.contains("is-active"));
        const nextIndex = currentIndex === -1
            ? 0
            : (currentIndex + direction + items.length) % items.length;
        items.forEach(item => item.classList.remove("is-active"));
        items[nextIndex].classList.add("is-active");
        items[nextIndex].scrollIntoView({block: "nearest"});
    }

    function selectComboboxOption(inputId, item) {
        setValue(inputId, item.dataset.value || item.textContent);
        const input = document.getElementById(inputId);
        if (input) {
            input.dispatchEvent(new Event("input", {bubbles: true}));
        }
        closeCombobox(inputId);
    }

    function visibleComboboxItems(menu) {
        return Array.from(menu.querySelectorAll("li")).filter(item => !item.hidden);
    }

    function comboboxMenu(inputId) {
        const input = document.getElementById(inputId);
        return input && input.getAttribute("aria-controls")
            ? document.getElementById(input.getAttribute("aria-controls"))
            : null;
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

    /** A year applies only once it has four digits, so the chart doesn't empty while one is being typed. */
    function fullYearOrNull(value) {
        return /^\d{4}$/.test(String(value || "").trim()) ? numberOrNull(value) : null;
    }

    function monthOrNull(value) {
        const normalizedValue = normalizeText(value);
        if (!normalizedValue) {
            return null;
        }

        const numericMonth = Number(normalizedValue);
        if (Number.isInteger(numericMonth) && numericMonth >= 1 && numericMonth <= 12) {
            return numericMonth;
        }

        const month = monthNames().find(option => {
            return normalizeText(option.longName) === normalizedValue
                || normalizeText(option.shortName) === normalizedValue;
        });
        return month ? month.number : null;
    }

    function monthOfDate(value) {
        const date = parseDate(String(value || ""));
        return date ? date.getMonth() + 1 : null;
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

    function monthNames() {
        const locale = i18n.locale || document.documentElement.lang || "en";
        return Array.from({length: 12}, (_, index) => {
            const date = new Date(2020, index, 1);
            return {
                number: index + 1,
                longName: new Intl.DateTimeFormat(locale, {month: "long"}).format(date),
                shortName: new Intl.DateTimeFormat(locale, {month: "short"}).format(date)
            };
        });
    }

    function normalizeText(value) {
        return String(value || "")
            .trim()
            .toLocaleLowerCase(i18n.locale || document.documentElement.lang || "en")
            .normalize("NFD")
            .replace(/[\u0300-\u036f]/g, "");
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

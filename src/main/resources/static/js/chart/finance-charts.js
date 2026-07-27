(function () {
    const i18n = window.financeI18n || {messages: {}};
    const messages = i18n.messages || {};
    let chart;
    let savingsChart;
    let monthlyIncomeChart;
    let monthlyExpenseChart;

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
        const financeData = [
            ...expenses.map(expense => ({...expense, financeType: "EXPENSE"})),
            ...profits.map(profit => ({...profit, financeType: "INCOME"}))
        ];

        renderFinanceChart(financeData);
        renderSavingsChart(financeData);
        renderMonthlyTotals(financeData);
    }

    function renderFinanceChart(financeData) {
        const container = document.getElementById("financeChart");
        if (!container) {
            return;
        }

        container.innerHTML = "";
        const aggregated = aggregate(financeData);
        const labels = Object.keys(aggregated).sort();

        if (!labels.length) {
            container.innerHTML = `<p class="empty-state">${escapeHtml(t("noRecordsYet", "No records yet."))}</p>`;
            return;
        }

        const valuesIncome = labels.map(date => aggregated[date].income);
        const valuesExpense = labels.map(date => aggregated[date].expense);
        chart = Utils.drawTwoStackBarChart("financeChart", labels, valuesIncome, valuesExpense, chart);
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

    function showChartError(container) {
        if (container) {
            container.textContent = t("couldNotLoadChart", "Could not load chart.");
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

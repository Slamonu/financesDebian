(function () {
    function renderFinanceChart(financeData) {
        if (!financeData) return;

        const containerId = "financeChart";
        const aggregated = aggregate(financeData);

        const labels = Object.keys(aggregated);
        const valuesIncome = labels.map(d => aggregated[d].income);
        const valuesExpense = labels.map(d => aggregated[d].expense);

        Utils.drawTwoStackBarChart(containerId, labels, valuesIncome, valuesExpense);
    }

    function getFinanceData() {
        const container = document.getElementById("financeChart");
        if (!container) {
            return null;
        }
        return JSON.parse(container.dataset.finance);
    }

    function aggregate(data){
        const aggregated = {};
        data.forEach(f => {
            if (!aggregated[f.date]) aggregated[f.date] = {income: 0, expense: 0};
            if (f.financeType === "INCOME") aggregated[f.date].income = f.amount;
            if (f.financeType === "EXPENSE") aggregated[f.date].expense = f.amount;
        });
        return aggregated;
    }

    function init() {
        renderFinanceChart(getFinanceData());
    }

    init();
})();
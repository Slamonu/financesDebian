(function () {
    function renderFinanceChart(financeData) {
        if (!financeData) return;

        const canvas = document.createElement("canvas");
        document.getElementById("financeChart").appendChild(canvas);

        const labels = financeData.map(f => f.date);
        const values = financeData.map(f => f.amount);

        new Chart(canvas, {
            type: "bar",
            data: {
                labels: labels,
                datasets: [{
                    label: "Gasto",
                    data: values
                }]
            }
        });
    }

    function getFinanceData() {
        const container = document.getElementById("financeChart");
        if (!container) {
            console.log("container finance chart is empty");
            return null;
        }
        return JSON.parse(container.dataset.finance);
    }

    function init() {
        console.log("Initializing");
        renderFinanceChart(getFinanceData());
    }

    init();
})();
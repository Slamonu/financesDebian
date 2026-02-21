const Utils = (function () {

    function drawTwoStackBarChart(containerId, labels, valuesIncome, valuesExpense) {
        const canvas = document.createElement("canvas");
        document.getElementById(containerId).appendChild(canvas);

        new Chart(canvas, {
            type: "bar",
            data: {
                labels: labels,
                datasets: [{
                    label: "Ganho",
                    data: valuesIncome,
                    borderColor: 'blue',
                    backgroundColor: 'blue',
                    stack: 'Stack 0',
                }, {
                    label: "Gasto",
                    data: valuesExpense,
                    borderColor: 'red',
                    backgroundColor: 'red',
                    stack: 'Stack 1',
                }]
            },
            options: {
                responsive: true,  // <--- enable resizing
                maintainAspectRatio: true, // allow it to stretch to div size
                interaction: {
                    intersect: false,
                },
                scales: {
                    x: {
                        stacked: true,
                        ticks: {
                            callback: function (value, index, ticks) {
                                return labels[value];
                            }
                        }
                    }
                }
            }
        });
    }
    return{
        drawTwoStackBarChart
    }

})();
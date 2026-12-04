const Utils = (function () {
    const messages = (window.financeI18n && window.financeI18n.messages) || {};

    function drawTwoStackBarChart(containerId, labels, valuesIncome, valuesExpense, existingChart, options = {}) {
        if (existingChart) {
            existingChart.destroy();
        }

        const canvas = document.createElement("canvas");
        document.getElementById(containerId).appendChild(canvas);

        return new Chart(canvas, {
            type: "bar",
            data: {
                labels: labels,
                datasets: [{
                    label: messages.chartIncome || "Income",
                    data: valuesIncome,
                    borderColor: '#14b8a6',
                    backgroundColor: '#14b8a6',
                    stack: 'Stack 0',
                }, {
                    label: messages.chartExpense || "Expense",
                    data: valuesExpense,
                    borderColor: '#dc2626',
                    backgroundColor: '#dc2626',
                    stack: 'Stack 1',
                }]
            },
            options: {
                ...barClickOptions(options.onBarClick),
                responsive: true,  // <--- enable resizing
                maintainAspectRatio: true, // allow it to stretch to div size
                interaction: {
                    intersect: false,
                },
                scales: {
                    x: {
                        stacked: true,
                        title: {
                            display: true,
                            text: axisTitle(options.xAxis)
                        },
                        ticks: {
                            callback: function (value) {
                                return formatAxisLabel(labels[value], options.xAxis);
                            }
                        }
                    },
                    y: {
                        beginAtZero: true,
                        title: {
                            display: true,
                            text: messages.chartValueAxis || "Value"
                        },
                        ticks: {
                            callback: function (value) {
                                return formatMoney(value);
                            }
                        }
                    }
                }
            }
        });
    }

    function drawSavingsBarChart(containerId, labels, valuesSavings, existingChart) {
        if (existingChart) {
            existingChart.destroy();
        }

        const canvas = document.createElement("canvas");
        canvas.setAttribute("aria-label", messages.chartSavings || "Savings");
        document.getElementById(containerId).appendChild(canvas);

        return new Chart(canvas, {
            type: "bar",
            data: {
                labels: labels,
                datasets: [{
                    label: messages.chartSavings || "Savings",
                    data: valuesSavings,
                    borderColor: valuesSavings.map(value => value >= 0 ? "#047857" : "#dc2626"),
                    backgroundColor: valuesSavings.map(value => value >= 0 ? "#10b981" : "#dc2626")
                }]
            },
            options: {
                responsive: true,
                maintainAspectRatio: false,
                plugins: {
                    legend: {
                        display: false
                    }
                },
                scales: {
                    x: {
                        title: {
                            display: true,
                            text: messages.chartMonthAxis || "Month"
                        },
                        ticks: {
                            callback: function (value) {
                                return formatMonthLabel(labels[value]);
                            }
                        }
                    },
                    y: {
                        title: {
                            display: true,
                            text: messages.chartValueAxis || "Value"
                        },
                        ticks: {
                            callback: function (value) {
                                return formatMoney(value);
                            }
                        }
                    }
                }
            }
        });
    }

    function drawMonthlyBarChart(containerId, labels, values, label, color, existingChart, options = {}) {
        if (existingChart) {
            existingChart.destroy();
        }

        const canvas = document.createElement("canvas");
        canvas.setAttribute("aria-label", label);
        document.getElementById(containerId).appendChild(canvas);

        return new Chart(canvas, {
            type: "bar",
            data: {
                labels: labels,
                datasets: [{
                    label: label,
                    data: values,
                    borderColor: color,
                    backgroundColor: color
                }]
            },
            options: {
                ...barClickOptions(options.onBarClick),
                responsive: true,
                maintainAspectRatio: false,
                plugins: {
                    legend: {
                        display: false
                    }
                },
                scales: {
                    x: {
                        title: {
                            display: true,
                            text: messages.chartMonthAxis || "Month"
                        },
                        ticks: {
                            callback: function (value) {
                                return formatMonthLabel(labels[value]);
                            }
                        }
                    },
                    y: {
                        beginAtZero: true,
                        title: {
                            display: true,
                            text: messages.chartValueAxis || "Value"
                        },
                        ticks: {
                            callback: function (value) {
                                return formatMoney(value);
                            }
                        }
                    }
                }
            }
        });
    }

    /**
     * Makes the bars clickable (#92): onBarClick(datasetIndex, index) gets the bar nearest the pointer along the
     * x axis, so a short bar can be clicked anywhere in its column. Bars with no amount are not clickable.
     */
    function barClickOptions(onBarClick) {
        if (typeof onBarClick !== "function") {
            return {};
        }
        return {
            onClick(event, elements, chart) {
                const bar = barAtEvent(chart, event);
                if (bar) {
                    onBarClick(bar.datasetIndex, bar.index);
                }
            },
            onHover(event, elements, chart) {
                chart.canvas.style.cursor = barAtEvent(chart, event) ? "pointer" : "default";
            }
        };
    }

    function barAtEvent(chart, event) {
        const bars = chart.getElementsAtEventForMode(event, "nearest", {intersect: false, axis: "x"}, true);
        return bars.find(bar => Number(chart.data.datasets[bar.datasetIndex].data[bar.index]) !== 0) || null;
    }

    function formatDayLabel(value) {
        const date = new Date(`${value}T00:00:00`);
        if (Number.isNaN(date.getTime())) {
            return value;
        }
        return new Intl.DateTimeFormat(document.documentElement.lang || "en", {
            day: "2-digit",
            month: "short"
        }).format(date);
    }

    function formatAxisLabel(value, xAxis) {
        if (xAxis === "year") {
            return value;
        }
        if (xAxis === "month") {
            return formatMonthLabel(value);
        }
        return formatDayLabel(value);
    }

    function axisTitle(xAxis) {
        if (xAxis === "year") {
            return messages.chartYearAxis || "Year";
        }
        if (xAxis === "month") {
            return messages.chartMonthAxis || "Month";
        }
        return messages.chartDayAxis || "Day";
    }

    function formatMoney(value) {
        return new Intl.NumberFormat(document.documentElement.lang || "en", {
            style: "currency",
            currency: "EUR",
            maximumFractionDigits: 0
        }).format(Number(value));
    }

    function formatMonthLabel(value) {
        const date = new Date(`${value}-01T00:00:00`);
        if (Number.isNaN(date.getTime())) {
            return value;
        }
        return new Intl.DateTimeFormat(document.documentElement.lang || "en", {
            month: "short",
            year: "numeric"
        }).format(date);
    }

    return{
        drawTwoStackBarChart,
        drawSavingsBarChart,
        drawMonthlyBarChart
    }

})();

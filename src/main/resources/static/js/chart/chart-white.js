// Chart.js colours for the dashboard. They come from the page's theme (#105): the --chart-* custom properties of
// styles.css, light or dark. When the theme changes (finance:themechange from theme.js) they are set again and every
// chart is redrawn.
(function () {
    function themeColour(name, fallback) {
        const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim();
        return value || fallback;
    }

    function applyChartTheme() {
        const text = themeColour("--chart-text", "#334155");
        const grid = themeColour("--chart-grid", "#e5e7eb");
        const tick = themeColour("--chart-tick", "#64748b");

        Chart.defaults.color = text;
        Chart.defaults.plugins.legend.labels.color = text;
        Chart.defaults.plugins.tooltip.titleColor = '#ffffff';
        Chart.defaults.plugins.tooltip.bodyColor = '#ffffff';

        // Default grid line style
        Chart.defaults.scales = {
            x: {
                grid: {
                    color: grid
                },
                ticks: {
                    color: tick
                }
            },
            y: {
                grid: {
                    color: grid
                },
                ticks: {
                    color: tick
                }
            }
        };
    }

    function redrawCharts() {
        Object.values(Chart.instances || {}).forEach(function (chart) {
            try {
                restyle(chart);
            } catch (error) {
                console.warn("Could not restyle a chart for the theme", error);
            }
        });
    }

    function restyle(chart) {
        const scales = chart.options && chart.options.scales ? chart.options.scales : {};
        Object.values(scales).forEach(function (scale) {
            if (scale.grid) {
                scale.grid.color = Chart.defaults.scales.x.grid.color;
            }
            if (scale.ticks) {
                scale.ticks.color = Chart.defaults.scales.x.ticks.color;
            }
        });
        if (chart.options && chart.options.plugins && chart.options.plugins.legend && chart.options.plugins.legend.labels) {
            chart.options.plugins.legend.labels.color = Chart.defaults.plugins.legend.labels.color;
        }
        chart.update("none");
    }

    applyChartTheme();

    window.addEventListener("finance:themechange", function () {
        applyChartTheme();
        redrawCharts();
    });
})();

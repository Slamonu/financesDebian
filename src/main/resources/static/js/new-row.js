/**
 * A record you add shows up in its table (#98): the page scrolls to its new row and highlights it for a few
 * seconds. Each page first makes sure the row is rendered (right page, filters that hid it cleared).
 */
(function () {
    const HIGHLIGHT_MS = 4000;

    window.highlightNewRow = function (row) {
        if (!row) {
            return;
        }
        row.classList.add("is-new");
        row.scrollIntoView({block: "center", behavior: "smooth"});
        window.setTimeout(() => row.classList.remove("is-new"), HIGHLIGHT_MS);
    };
})();

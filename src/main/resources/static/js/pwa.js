(function () {
    if (!("serviceWorker" in navigator)) {
        return;
    }

    window.addEventListener("load", function () {
        navigator.serviceWorker.register("/sw.js").catch(function () {
            // The site still works normally if the browser blocks service workers.
        });
    });
})();

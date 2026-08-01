(function () {
    let deferredInstallPrompt = null;

    function isRunningInstalled() {
        return window.matchMedia("(display-mode: standalone)").matches
            || window.navigator.standalone === true;
    }

    function installButtons() {
        return Array.from(document.querySelectorAll("[data-pwa-install]"));
    }

    function setInstallButtonsVisible(isVisible) {
        installButtons().forEach(function (button) {
            button.hidden = !isVisible;
            button.disabled = !isVisible;
        });
    }

    async function installApp() {
        if (!deferredInstallPrompt) {
            setInstallButtonsVisible(false);
            return;
        }

        const installPrompt = deferredInstallPrompt;
        deferredInstallPrompt = null;
        setInstallButtonsVisible(false);

        installPrompt.prompt();
        try {
            await installPrompt.userChoice;
        } catch (error) {
            // Some browsers do not expose a settled install choice.
        }
    }

    function bindInstallButtons() {
        installButtons().forEach(function (button) {
            button.addEventListener("click", installApp);
        });
        setInstallButtonsVisible(Boolean(deferredInstallPrompt) && !isRunningInstalled());
    }

    if (!("serviceWorker" in navigator)) {
        document.addEventListener("DOMContentLoaded", bindInstallButtons);
        return;
    }

    window.addEventListener("beforeinstallprompt", function (event) {
        event.preventDefault();
        deferredInstallPrompt = event;
        setInstallButtonsVisible(!isRunningInstalled());
    });

    window.addEventListener("appinstalled", function () {
        deferredInstallPrompt = null;
        setInstallButtonsVisible(false);
    });

    document.addEventListener("DOMContentLoaded", bindInstallButtons);

    window.addEventListener("load", function () {
        navigator.serviceWorker.register("/sw.js").catch(function () {
            // The site still works normally if the browser blocks service workers.
        });
    });
})();

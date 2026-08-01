(function () {
    let deferredInstallPrompt = null;

    function isRunningInstalled() {
        return window.matchMedia("(display-mode: standalone)").matches
            || window.navigator.standalone === true;
    }

    function isAndroid() {
        return /Android/i.test(window.navigator.userAgent || "");
    }

    function installButtons() {
        return Array.from(document.querySelectorAll("[data-pwa-install]"));
    }

    function shouldShowInstallButton() {
        return !isRunningInstalled() && (Boolean(deferredInstallPrompt) || isAndroid());
    }

    function setInstallButtonsVisible(isVisible) {
        installButtons().forEach(function (button) {
            button.hidden = !isVisible;
            button.disabled = !isVisible;
        });
    }

    function manualInstallMessage() {
        const button = installButtons().find(function (installButton) {
            return installButton.dataset.pwaInstallInstructions;
        });
        return button
            ? button.dataset.pwaInstallInstructions
            : "To install, open Chrome's menu and choose Install app or Add to Home screen.";
    }

    function showManualInstallInstructions() {
        window.alert(manualInstallMessage());
    }

    async function installApp() {
        if (!deferredInstallPrompt) {
            showManualInstallInstructions();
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
        setInstallButtonsVisible(shouldShowInstallButton());
    }

    if (!("serviceWorker" in navigator)) {
        document.addEventListener("DOMContentLoaded", bindInstallButtons);
        return;
    }

    window.addEventListener("beforeinstallprompt", function (event) {
        event.preventDefault();
        deferredInstallPrompt = event;
        setInstallButtonsVisible(shouldShowInstallButton());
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

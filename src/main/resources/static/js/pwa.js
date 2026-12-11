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

    // Update app (#116), only in the installed app: fetch the newest release straight away instead of waiting for
    // the saved CSS and JS to be refreshed in the background.
    const UPDATE_WAIT_MS = 15000;

    function updateButtons() {
        return Array.from(document.querySelectorAll("[data-pwa-update]"));
    }

    function bindUpdateButtons() {
        updateButtons().forEach(function (button) {
            button.hidden = !isRunningInstalled();
            button.addEventListener("click", function () {
                updateApp(button);
            });
        });
    }

    /** Fails when the server can't be reached, before anything saved is touched. */
    async function checkServerReachable() {
        const response = await fetch("/sw.js", {cache: "no-store"});
        if (!response.ok) {
            throw new Error("The server answered " + response.status);
        }
    }

    /** Resolves once a newer service worker controls the page, or straight away when there is none. */
    function newServiceWorkerInControl(registration) {
        if (!registration.installing && !registration.waiting) {
            return Promise.resolve();
        }
        return new Promise(function (resolve) {
            const timer = window.setTimeout(resolve, UPDATE_WAIT_MS);
            navigator.serviceWorker.addEventListener("controllerchange", function () {
                window.clearTimeout(timer);
                resolve();
            }, {once: true});
        });
    }

    /** Deletes the saved CSS and JS (the runtime caches) so the reload fetches them from the server. */
    async function dropSavedFiles() {
        if (!("caches" in window)) {
            return;
        }
        const names = await caches.keys();
        await Promise.all(names
            .filter(function (name) {
                return name.startsWith("my-wallet-pwa-") && name.endsWith(":runtime");
            })
            .map(function (name) {
                return caches.delete(name);
            }));
    }

    async function updateApp(button) {
        if (button.disabled) {
            return;
        }
        button.disabled = true;
        button.setAttribute("aria-busy", "true");
        try {
            await checkServerReachable();
        } catch (error) {
            button.disabled = false;
            button.removeAttribute("aria-busy");
            window.alert(button.dataset.pwaUpdateOffline || "Can't reach the server. Try again when you're online.");
            return;
        }
        try {
            const registration = "serviceWorker" in navigator
                ? await navigator.serviceWorker.getRegistration()
                : undefined;
            if (registration) {
                await registration.update();
                await newServiceWorkerInControl(registration);
            }
            await dropSavedFiles();
        } catch (error) {
            // The reload below still loads the newest pages; the saved files are refreshed in the background.
        }
        window.location.reload();
    }

    function bindInstallButtons() {
        installButtons().forEach(function (button) {
            button.addEventListener("click", installApp);
        });
        setInstallButtonsVisible(shouldShowInstallButton());
    }

    document.addEventListener("DOMContentLoaded", bindUpdateButtons);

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

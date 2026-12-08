(function () {
    const tokenKey = "finance.jwt";
    const userKey = "finance.user";

    function getToken() {
        return localStorage.getItem(tokenKey) || "";
    }

    function setSession(authenticationResponse) {
        localStorage.setItem(tokenKey, authenticationResponse.accessToken);
        localStorage.setItem(userKey, JSON.stringify(authenticationResponse.user));
        adoptAccountTheme(authenticationResponse.user);
    }

    /** The user's own theme (#105) replaces the one this device last used, unless a choice is still unsaved. */
    function adoptAccountTheme(user) {
        if (window.financeTheme) {
            window.financeTheme.adoptAccountTheme(user);
        }
    }

    function clearSession() {
        localStorage.removeItem(tokenKey);
        localStorage.removeItem(userKey);
        clearCachedApiData();
    }

    function clearCachedApiData() {
        if (!("serviceWorker" in navigator) || !navigator.serviceWorker.controller) {
            return;
        }

        navigator.serviceWorker.controller.postMessage({type: "CLEAR_API_CACHE"});
    }

    function redirectToLogin() {
        const currentPath = window.location.pathname + window.location.search + window.location.hash;
        window.location.replace("/login?redirect=" + encodeURIComponent(currentPath));
    }

    function redirectAfterLogin() {
        const params = new URLSearchParams(window.location.search);
        const redirect = params.get("redirect");
        if (redirect && redirect.startsWith("/") && !redirect.startsWith("//") && redirect !== "/login") {
            window.location.replace(redirect);
            return;
        }
        window.location.replace("/dashboard");
    }

    function requireLogin() {
        if (!getToken()) {
            redirectToLogin();
            return;
        }
        verifySession();
    }

    async function verifySession() {
        try {
            const response = await fetch("/api/auth/me", {
                headers: {
                    "Authorization": `Bearer ${getToken()}`
                }
            });

            if (response.status === 401 || response.status === 403) {
                handleUnauthorized();
                return;
            }

            if (!response.ok) {
                window.dispatchEvent(new CustomEvent("finance:offline-session"));
                return;
            }

            const user = await response.json();
            localStorage.setItem(userKey, JSON.stringify(user));
            adoptAccountTheme(user);
        } catch (error) {
            if (getToken()) {
                window.dispatchEvent(new CustomEvent("finance:offline-session"));
                return;
            }
            handleUnauthorized();
        }
    }

    function handleUnauthorized() {
        clearSession();
        redirectToLogin();
    }

    window.financeAuth = {
        getToken,
        setSession,
        clearSession,
        redirectAfterLogin,
        requireLogin,
        handleUnauthorized
    };

    document.addEventListener("DOMContentLoaded", function () {
        document.querySelectorAll("[data-auth-logout]").forEach(function (button) {
            button.addEventListener("click", function () {
                clearSession();
                window.location.replace("/login");
            });
        });
    });

    if (document.documentElement.dataset.requireAuth === "true") {
        requireLogin();
    }
})();

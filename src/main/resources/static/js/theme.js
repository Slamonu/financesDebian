// Dark mode (#105). Loaded without `defer` in every page's head, so <html> gets its theme before the page draws.
//
// - data-theme ("light" or "dark") is what the stylesheet reads; data-theme-preference is the choice
//   ("system", "light" or "dark"). System follows the phone or PC setting, and changes with it.
// - The device keeps the last choice (finance.theme), for the first paint, the login page and offline pages.
// - The user's own theme comes with /api/auth/me and the login answer: auth-guard.js hands the user over through
//   adoptAccountTheme(). The sidebar's Theme select saves with PUT /api/auth/me/theme; when that fails (offline)
//   the choice is marked unsaved for that user (finance.themeUnsaved) and is sent the next time the user is loaded,
//   instead of taking the server's value.
// - Every change of the drawn theme fires finance:themechange on window (the charts redraw).
(function () {
    const preferenceKey = "finance.theme";
    const unsavedKey = "finance.themeUnsaved";
    const preferences = ["system", "light", "dark"];
    const darkQuery = typeof window.matchMedia === "function" ? window.matchMedia("(prefers-color-scheme: dark)") : null;
    const root = document.documentElement;

    function read(key) {
        try {
            return window.localStorage.getItem(key);
        } catch (error) {
            return null;
        }
    }

    function write(key, value) {
        try {
            if (value === null) {
                window.localStorage.removeItem(key);
            } else {
                window.localStorage.setItem(key, value);
            }
        } catch (error) {
            // Storage can be unavailable (private mode); the theme still applies to this page.
        }
    }

    function normalise(value) {
        const preference = String(value || "").toLowerCase();
        return preferences.includes(preference) ? preference : "system";
    }

    function preference() {
        return normalise(read(preferenceKey));
    }

    function resolve(choice) {
        if (choice === "system") {
            return darkQuery && darkQuery.matches ? "dark" : "light";
        }
        return choice;
    }

    function syncSelects(choice) {
        document.querySelectorAll("select[data-theme-select]").forEach(function (select) {
            select.value = choice;
        });
    }

    function apply(choice) {
        const theme = resolve(choice);
        const changed = root.dataset.theme !== theme;
        root.dataset.themePreference = choice;
        root.dataset.theme = theme;
        syncSelects(choice);
        if (changed) {
            window.dispatchEvent(new CustomEvent("finance:themechange", {detail: {theme: theme, preference: choice}}));
        }
    }

    function remember(choice) {
        write(preferenceKey, choice);
        apply(choice);
    }

    function currentUserId() {
        try {
            const user = JSON.parse(read("finance.user") || "null");
            return user && user.id != null ? String(user.id) : null;
        } catch (error) {
            return null;
        }
    }

    function token() {
        return read("finance.jwt") || "";
    }

    let saving = false;

    async function save(choice, userId) {
        if (!token()) {
            return;
        }
        write(unsavedKey, userId);
        saving = true;
        try {
            const response = await fetch("/api/auth/me/theme", {
                method: "PUT",
                headers: {
                    "Content-Type": "application/json",
                    "Authorization": `Bearer ${token()}`
                },
                body: JSON.stringify({theme: choice.toUpperCase()})
            });
            if (!response.ok) {
                return;
            }
            const user = await response.json();
            if (preference() === choice) {
                write(unsavedKey, null);
            }
            write("finance.user", JSON.stringify(user));
        } catch (error) {
            // Offline: the choice stays on the device and is saved the next time the user is loaded.
        } finally {
            saving = false;
        }
    }

    /** Called by auth-guard.js with the user from /api/auth/me or the login answer. */
    function adoptAccountTheme(user) {
        if (!user || !user.theme) {
            return;
        }
        const userId = user.id != null ? String(user.id) : null;
        const local = preference();
        if (userId !== null && read(unsavedKey) === userId) {
            if (saving) {
                return; // The choice is on its way to the server; this user was loaded before it arrived.
            }
            if (normalise(user.theme) === local) {
                write(unsavedKey, null);
            } else {
                save(local, userId);
            }
            return;
        }
        write(unsavedKey, null);
        remember(normalise(user.theme));
    }

    /** The user picked a theme in the sidebar. */
    function choose(value) {
        const choice = normalise(value);
        remember(choice);
        save(choice, currentUserId());
    }

    apply(preference());

    if (darkQuery) {
        const follow = function () {
            if (root.dataset.themePreference === "system") {
                apply("system");
            }
        };
        if (typeof darkQuery.addEventListener === "function") {
            darkQuery.addEventListener("change", follow);
        } else if (typeof darkQuery.addListener === "function") {
            darkQuery.addListener(follow);
        }
    }

    // Another tab changed the theme.
    window.addEventListener("storage", function (event) {
        if (event.key === preferenceKey) {
            apply(preference());
        }
    });

    document.addEventListener("DOMContentLoaded", function () {
        syncSelects(root.dataset.themePreference);
        document.querySelectorAll("select[data-theme-select]").forEach(function (select) {
            select.addEventListener("change", function () {
                choose(select.value);
            });
        });
    });

    window.financeTheme = {
        preference,
        choose,
        adoptAccountTheme
    };
})();

// Phone navigation (#114). Below 981px (see styles.css) the sidebar is a top bar, and its menu button opens a panel with
// every page in one list. The PC sidebar never shows the button, so this only matters on phones; marking the current
// page applies to both layouts.
(function () {
    "use strict";

    const sidebar = document.querySelector("[data-sidebar]");
    if (!sidebar) {
        return;
    }
    const toggle = sidebar.querySelector("[data-sidebar-toggle]");
    const menu = sidebar.querySelector("[data-sidebar-menu]");
    const phoneLayout = window.matchMedia("(max-width: 980px)");

    function normalisedPath(pathname) {
        return pathname.replace(/\/+$/, "") || "/";
    }

    function markCurrentPage() {
        const current = normalisedPath(window.location.pathname);
        sidebar.querySelectorAll("a.sidebar-btn[href]").forEach(link => {
            if (normalisedPath(new URL(link.href, window.location.href).pathname) === current) {
                link.setAttribute("aria-current", "page");
            }
        });
    }

    function isOpen() {
        return toggle.getAttribute("aria-expanded") === "true";
    }

    function setOpen(open) {
        sidebar.classList.toggle("is-menu-open", open);
        document.documentElement.classList.toggle("sidebar-menu-open", open);
        toggle.setAttribute("aria-expanded", String(open));
        const label = open ? toggle.dataset.labelClose : toggle.dataset.labelOpen;
        if (label) {
            toggle.setAttribute("aria-label", label);
        }
    }

    markCurrentPage();
    if (!toggle || !menu) {
        return;
    }

    toggle.addEventListener("click", () => setOpen(!isOpen()));

    document.addEventListener("keydown", event => {
        if (event.key === "Escape" && isOpen()) {
            setOpen(false);
            toggle.focus();
        }
    });

    menu.addEventListener("click", event => {
        if (event.target.closest("a[href]")) {
            setOpen(false);
        }
    });

    phoneLayout.addEventListener("change", event => {
        if (!event.matches) {
            setOpen(false);
        }
    });

    // A page restored from the back-forward cache keeps its DOM, so it would come back with the menu open.
    window.addEventListener("pageshow", event => {
        if (event.persisted) {
            setOpen(false);
        }
    });
})();

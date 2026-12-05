// History page (#94): who created, changed or deleted what in the shared account, and when, newest first.
(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const tableBody = document.getElementById("historyTableBody");
    const filterForm = document.getElementById("historyFilterForm");
    const personFilter = document.getElementById("historyPersonFilter");
    const typeFilter = document.getElementById("historyTypeFilter");
    const refreshButton = document.getElementById("refreshHistory");
    const statusText = document.getElementById("historyStatus");

    async function init() {
        if (!window.financeAuth || !window.financeAuth.getToken()) {
            return;
        }
        filterForm.addEventListener("change", load);
        filterForm.addEventListener("submit", event => {
            event.preventDefault();
            load();
        });
        refreshButton.addEventListener("click", load);
        if (window.financePeople) {
            const members = await window.financePeople.members();
            window.financePeople.fill(personFilter, members, {everyone: true});
        }
        await load();
    }

    async function load() {
        const parameters = new URLSearchParams();
        if (personFilter.value) {
            parameters.set("personId", personFilter.value);
        }
        if (typeFilter.value) {
            parameters.set("entityType", typeFilter.value);
        }
        const query = parameters.toString();
        try {
            const response = await fetch(`/api/history${query ? `?${query}` : ""}`, {
                headers: {"Authorization": `Bearer ${window.financeAuth.getToken()}`}
            });
            if (response.status === 401) {
                window.financeAuth.handleUnauthorized();
                return;
            }
            const body = await response.json().catch(() => null);
            if (!response.ok) {
                throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
            }
            render(body || []);
            setStatus("");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function render(entries) {
        if (!entries.length) {
            tableBody.innerHTML = `<tr><td colspan="4">${escapeHtml(t("historyEmpty", "No changes yet."))}</td></tr>`;
            return;
        }
        tableBody.innerHTML = entries.map(entry => `
            <tr data-history-id="${escapeHtml(entry.id)}" data-action="${escapeHtml(entry.action)}">
                <td class="history-when">${escapeHtml(formatDateTime(entry.occurredAt))}</td>
                <td>${escapeHtml(entry.actorName || "")}</td>
                <td>
                    <span class="history-action">${escapeHtml(actionLabel(entry))}</span>
                    <span class="history-label">${escapeHtml(entry.entityLabel || "")}</span>
                </td>
                <td>${renderChanges(entry)}</td>
            </tr>
        `).join("");
    }

    /** "Expense created", "Category deleted", … */
    function actionLabel(entry) {
        const type = t(`historyType_${entry.entityType}`, entry.entityType);
        const action = t(`historyAction_${entry.action}`, entry.action.toLowerCase());
        return `${type} · ${action}`;
    }

    function renderChanges(entry) {
        const changes = entry.changes || [];
        if (!changes.length) {
            return "";
        }
        return `<ul class="history-changes">${changes.map(change => `
            <li>
                <span class="history-field">${escapeHtml(t(`historyField_${change.field}`, change.field))}</span>
                ${renderChange(entry.action, change)}
            </li>
        `).join("")}</ul>`;
    }

    function renderChange(action, change) {
        const before = valueText(change.field, change.before);
        const after = valueText(change.field, change.after);
        if (action === "CREATED") {
            return `<span class="history-after">${escapeHtml(after)}</span>`;
        }
        if (action === "DELETED") {
            return `<span class="history-before">${escapeHtml(before)}</span>`;
        }
        return `<span class="history-before">${escapeHtml(before)}</span> → <span class="history-after">${escapeHtml(after)}</span>`;
    }

    function valueText(field, value) {
        if (value === null || value === undefined || value === "") {
            return t("historyEmptyValue", "(empty)");
        }
        if (value === "true" || value === "false") {
            return value === "true" ? t("historyYes", "yes") : t("historyNo", "no");
        }
        if (field === "type") {
            return t(`historyCategoryType_${value}`, value);
        }
        if (field === "expiresAt") {
            return formatDateTime(value);
        }
        return value;
    }

    function formatDateTime(value) {
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) {
            return String(value || "");
        }
        return new Intl.DateTimeFormat(i18n.locale || "en", {dateStyle: "short", timeStyle: "short"}).format(date);
    }

    function setStatus(message, type) {
        statusText.textContent = message;
        statusText.classList.toggle("is-error", type === "error");
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function escapeHtml(value) {
        return String(value == null ? "" : value)
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll("\"", "&quot;")
            .replaceAll("'", "&#039;");
    }

    init();
})();

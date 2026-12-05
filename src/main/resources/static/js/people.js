// The members of the signed-in user's shared account (#94), loaded once per page, and helpers to fill the
// Person pickers and filters. A failure (offline, older server) leaves the list empty: pages then work as before.
(function () {
    const messages = (window.financeI18n && window.financeI18n.messages) || {};
    let membersPromise = null;

    function members() {
        if (!membersPromise) {
            membersPromise = fetchMembers();
        }
        return membersPromise;
    }

    async function fetchMembers() {
        if (!window.financeAuth || !window.financeAuth.getToken()) {
            return [];
        }
        try {
            const response = await fetch("/api/account/members", {
                headers: {"Authorization": `Bearer ${window.financeAuth.getToken()}`}
            });
            if (!response.ok) {
                return [];
            }
            const body = await response.json();
            return Array.isArray(body) ? body : [];
        } catch (error) {
            return [];
        }
    }

    /** The signed-in member, or null. */
    function me(list) {
        return (list || []).find(member => member.you) || null;
    }

    /**
     * Fills a Person select with the members. With `everyone`, the first option (value "") means all members.
     * Keeps the current choice when it is still a member; otherwise picks `fallbackId` (or "").
     */
    function fill(select, list, options) {
        if (!select) {
            return;
        }
        const settings = options || {};
        const previous = select.value;
        const choices = [];
        if (settings.everyone) {
            choices.push(`<option value="">${escapeHtml(t("personEveryone", "Everyone"))}</option>`);
        }
        (list || []).forEach(member => {
            choices.push(`<option value="${escapeHtml(member.id)}">${escapeHtml(label(member))}</option>`);
        });
        select.innerHTML = choices.join("");
        const ids = (list || []).map(member => String(member.id));
        if (previous && ids.includes(previous)) {
            select.value = previous;
        } else if (settings.fallbackId != null && ids.includes(String(settings.fallbackId))) {
            select.value = String(settings.fallbackId);
        } else if (settings.everyone) {
            select.value = "";
        }
        // A shared account is the only case where choosing a person makes sense.
        const field = select.closest("[data-person-field]");
        if (field) {
            field.hidden = (list || []).length < 2;
        }
    }

    function label(member) {
        return member.you ? `${member.name} (${t("personYou", "you")})` : member.name;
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

    window.financePeople = {members, me, fill};
})();

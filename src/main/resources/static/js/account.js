// Account page (#94): the members of the shared account and, for its owner, the one-time invite links.
(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const membersTableBody = document.getElementById("accountMembersTableBody");
    const invitesPanel = document.getElementById("accountInvitesPanel");
    const invitesTableBody = document.getElementById("accountInvitesTableBody");
    const createInviteButton = document.getElementById("createInvite");
    const newInviteBox = document.getElementById("newInviteBox");
    const newInviteLink = document.getElementById("newInviteLink");
    const newInviteExpiry = document.getElementById("newInviteExpiry");
    const copyInviteLinkButton = document.getElementById("copyInviteLink");
    const memberNote = document.getElementById("accountMemberNote");
    const statusText = document.getElementById("accountStatus");

    async function init() {
        if (!window.financeAuth || !window.financeAuth.getToken()) {
            return;
        }
        createInviteButton.addEventListener("click", createInvite);
        copyInviteLinkButton.addEventListener("click", copyInviteLink);
        invitesTableBody.addEventListener("click", event => {
            const button = event.target.closest("[data-revoke-invite]");
            if (button) {
                revokeInvite(button.dataset.revokeInvite);
            }
        });
        await loadMembers();
    }

    async function loadMembers() {
        try {
            const members = await apiFetch("/api/account/members");
            renderMembers(members);
            const me = members.find(member => member.you);
            const isOwner = Boolean(me && me.accountOwner);
            invitesPanel.hidden = !isOwner;
            memberNote.hidden = isOwner;
            if (isOwner) {
                await loadInvites();
            }
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function renderMembers(members) {
        membersTableBody.innerHTML = members.map(member => `
            <tr data-member-id="${escapeHtml(member.id)}">
                <td>${escapeHtml(member.name)}${member.you ? ` <span class="category-flag">${escapeHtml(t("personYou", "you"))}</span>` : ""}</td>
                <td>${escapeHtml(member.email)}</td>
                <td>${escapeHtml(member.accountOwner ? t("accountOwnerRole", "Owner") : t("accountMemberRole", "Member"))}</td>
            </tr>
        `).join("");
    }

    async function loadInvites() {
        const invites = await apiFetch("/api/account/invites");
        if (!invites.length) {
            invitesTableBody.innerHTML = `<tr><td colspan="3">${escapeHtml(t("accountNoInvites", "No pending invites."))}</td></tr>`;
            return;
        }
        invitesTableBody.innerHTML = invites.map(invite => `
            <tr data-invite-id="${escapeHtml(invite.id)}">
                <td>${escapeHtml(formatDateTime(invite.createdAt))}</td>
                <td>${escapeHtml(formatDateTime(invite.expiresAt))}</td>
                <td class="actions-column">
                    <button class="danger-action" type="button" data-revoke-invite="${escapeHtml(invite.id)}">${escapeHtml(t("accountRevokeInvite", "Revoke"))}</button>
                </td>
            </tr>
        `).join("");
    }

    async function createInvite() {
        try {
            const invite = await apiFetch("/api/account/invites", {method: "POST"});
            newInviteLink.value = `${window.location.origin}/login?invite=${encodeURIComponent(invite.token)}`;
            newInviteExpiry.textContent = t("accountInviteExpiry", "Works once, until {date}.")
                .replace("{date}", formatDateTime(invite.expiresAt));
            newInviteBox.hidden = false;
            newInviteLink.select();
            setStatus(t("accountInviteCreated", "Invite link created. Send it to the person you want to share with."), "success");
            await loadInvites();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function copyInviteLink() {
        newInviteLink.select();
        try {
            await navigator.clipboard.writeText(newInviteLink.value);
            setStatus(t("accountLinkCopied", "Link copied."), "success");
        } catch (error) {
            setStatus(t("accountCopyManually", "Copy the link from the box."), "error");
        }
    }

    async function revokeInvite(inviteId) {
        if (!window.confirm(t("accountRevokeConfirm", "Revoke this invite? Its link will stop working."))) {
            return;
        }
        try {
            await apiFetch(`/api/account/invites/${encodeURIComponent(inviteId)}`, {method: "DELETE"});
            newInviteBox.hidden = true;
            newInviteLink.value = "";
            setStatus(t("accountInviteRevoked", "Invite revoked."), "success");
            await loadInvites();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function apiFetch(path, options) {
        const response = await fetch(path, {
            ...options,
            headers: {
                "Authorization": `Bearer ${window.financeAuth.getToken()}`,
                ...(options && options.headers ? options.headers : {})
            }
        });
        if (response.status === 401) {
            window.financeAuth.handleUnauthorized();
            throw new Error(t("authenticationExpired", "Authentication expired"));
        }
        const contentType = response.headers.get("content-type") || "";
        const body = contentType.includes("application/json") ? await response.json() : null;
        if (!response.ok) {
            throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
        }
        return body;
    }

    function formatDateTime(value) {
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) {
            return "";
        }
        return new Intl.DateTimeFormat(i18n.locale || "en", {dateStyle: "medium", timeStyle: "short"}).format(date);
    }

    function setStatus(message, type) {
        statusText.textContent = message;
        statusText.classList.toggle("is-error", type === "error");
        statusText.classList.toggle("is-success", type === "success");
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

(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const refreshButton = document.getElementById("refreshVendors");
    const toggleFormButton = document.getElementById("toggleVendorForm");
    const cancelFormButton = document.getElementById("cancelVendorForm");
    const formPanel = document.getElementById("vendorFormPanel");
    const form = document.getElementById("vendorForm");
    const statusText = document.getElementById("vendorsStatus");
    const summary = document.getElementById("vendorsSummary");
    const tableBody = document.getElementById("vendorsTableBody");
    let vendors = [];
    // Rows are read-only until their Edit button is clicked.
    const editingIds = new Set();

    if (!form || !tableBody) {
        return;
    }

    refreshButton.addEventListener("click", refreshVendors);
    toggleFormButton.addEventListener("click", () => setFormVisible(formPanel.hidden));
    cancelFormButton.addEventListener("click", () => setFormVisible(false));
    form.addEventListener("submit", createVendor);
    refreshVendors();

    function setFormVisible(visible) {
        formPanel.hidden = !visible;
        toggleFormButton.setAttribute("aria-expanded", String(visible));
        toggleFormButton.textContent = visible ? t("vendorHideForm", "Close new vendor") : t("vendorShowForm", "New vendor");
        if (visible) {
            document.getElementById("vendorName").focus();
        } else {
            form.reset();
        }
    }

    async function refreshVendors() {
        try {
            const data = await apiFetch("/api/vendors");
            vendors = Array.isArray(data) ? data : [];
            renderVendors();
            setStatus(t("vendorsLoaded", "Vendors loaded."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    async function createVendor(event) {
        event.preventDefault();
        const formData = new FormData(form);
        const request = normalizeRequest({
            name: formData.get("name"),
            nif: formData.get("nif"),
            location: formData.get("location")
        });
        if (!request) {
            return;
        }
        try {
            const created = await apiFetch("/api/vendors", {method: "POST", body: JSON.stringify(request)});
            setFormVisible(false);
            await refreshVendors();
            // A vendor you add shows up in the table (#98).
            if (created && created.id !== undefined && window.highlightNewRow) {
                window.highlightNewRow(tableBody.querySelector(`tr[data-vendor-id="${CSS.escape(String(created.id))}"]`));
            }
            setStatus(t("vendorCreated", "Vendor created."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function renderVendors() {
        if (!vendors.length) {
            tableBody.innerHTML = `<tr><td colspan="5">${escapeHtml(t("vendorsNoVendors", "No vendors stored yet."))}</td></tr>`;
            summary.textContent = t("vendorsNoVendors", "No vendors stored yet.");
            return;
        }
        summary.textContent = t("vendorsCount", "{count} vendor(s) stored.").replace("{count}", vendors.length);
        tableBody.innerHTML = vendors.map(vendor => vendorRowHtml(vendor, editingIds.has(String(vendor.id)))).join("");
        tableBody.querySelectorAll("[data-vendor-edit-start]").forEach(button => button.addEventListener("click", event => {
            startEditing(event.currentTarget.closest("tr").dataset.vendorId);
        }));
        tableBody.querySelectorAll("[data-vendor-cancel]").forEach(button => button.addEventListener("click", event => {
            stopEditing(event.currentTarget.closest("tr").dataset.vendorId);
        }));
        tableBody.querySelectorAll("[data-vendor-save]").forEach(button => button.addEventListener("click", updateVendor));
        tableBody.querySelectorAll("[data-vendor-delete]").forEach(button => button.addEventListener("click", deleteVendor));
        tableBody.querySelectorAll("[data-vendor-edit]").forEach(input => input.addEventListener("keydown", handleEditKeys));
    }

    function vendorRowHtml(vendor, editing) {
        const deleteButton = `<button class="danger-action compact-action" type="button" data-vendor-delete${vendor.purchaseInvoiceCount ? ` disabled title="${escapeHtml(t("vendorInUse", "Used by purchase invoices"))}"` : ""}>${escapeHtml(t("productDelete", "Delete"))}</button>`;
        if (!editing) {
            return `
            <tr data-vendor-id="${escapeHtml(vendor.id)}">
                <td>${escapeHtml(vendor.name)}</td>
                <td>${optionalText(vendor.nif)}</td>
                <td>${optionalText(vendor.location)}</td>
                <td>${escapeHtml(vendor.purchaseInvoiceCount || 0)}</td>
                <td class="actions-column">
                    <div class="table-action-row">
                        <button class="secondary-action compact-action" type="button" data-vendor-edit-start>${escapeHtml(t("productEdit", "Edit"))}</button>
                        ${deleteButton}
                    </div>
                </td>
            </tr>`;
        }
        return `
            <tr data-vendor-id="${escapeHtml(vendor.id)}" class="is-editing">
                <td><input class="inline-input" data-vendor-edit="name" type="text" maxlength="255" value="${escapeHtml(vendor.name)}" aria-label="${escapeHtml(t("vendorName", "Vendor name"))}"></td>
                <td><input class="inline-input" data-vendor-edit="nif" type="text" inputmode="numeric" maxlength="20" value="${escapeHtml(vendor.nif || "")}" aria-label="NIF"></td>
                <td><input class="inline-input" data-vendor-edit="location" type="text" maxlength="255" value="${escapeHtml(vendor.location || "")}" aria-label="${escapeHtml(t("vendorLocation", "Location"))}"></td>
                <td>${escapeHtml(vendor.purchaseInvoiceCount || 0)}</td>
                <td class="actions-column">
                    <div class="table-action-row">
                        <button class="secondary-action compact-action" type="button" data-vendor-save>${escapeHtml(t("productSave", "Save"))}</button>
                        <button class="secondary-action compact-action" type="button" data-vendor-cancel>${escapeHtml(t("productCancelEdit", "Cancel"))}</button>
                        ${deleteButton}
                    </div>
                </td>
            </tr>`;
    }

    function optionalText(value) {
        return value ? escapeHtml(value) : `<span class="muted-text">—</span>`;
    }

    function startEditing(id) {
        editingIds.add(String(id));
        renderVendors();
        const input = tableBody.querySelector(`tr[data-vendor-id="${CSS.escape(String(id))}"] [data-vendor-edit="name"]`);
        if (input) {
            input.focus();
            input.select();
        }
    }

    function stopEditing(id) {
        editingIds.delete(String(id));
        renderVendors();
    }

    function handleEditKeys(event) {
        const row = event.currentTarget.closest("tr");
        if (event.key === "Enter") {
            event.preventDefault();
            const saveButton = row.querySelector("[data-vendor-save]");
            if (saveButton) {
                saveButton.click();
            }
        } else if (event.key === "Escape") {
            event.preventDefault();
            stopEditing(row.dataset.vendorId);
        }
    }

    async function updateVendor(event) {
        const row = event.currentTarget.closest("tr");
        const request = normalizeRequest({
            name: editValue(row, "name"),
            nif: editValue(row, "nif"),
            location: editValue(row, "location")
        });
        if (!request) {
            return;
        }
        try {
            await apiFetch(`/api/vendors/${encodeURIComponent(row.dataset.vendorId)}`, {method: "PUT", body: JSON.stringify(request)});
            editingIds.delete(String(row.dataset.vendorId));
            await refreshVendors();
            setStatus(t("vendorUpdated", "Vendor updated."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    async function deleteVendor(event) {
        const row = event.currentTarget.closest("tr");
        if (!window.confirm(t("vendorDeleteConfirm", "Delete this vendor?"))) {
            return;
        }
        try {
            await apiFetch(`/api/vendors/${encodeURIComponent(row.dataset.vendorId)}`, {method: "DELETE"});
            await refreshVendors();
            setStatus(t("vendorDeleted", "Vendor deleted."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function normalizeRequest(request) {
        request.name = String(request.name || "").trim();
        request.nif = String(request.nif || "").trim();
        request.location = String(request.location || "").trim();
        if (!request.name) {
            setStatus(t("vendorNameRequired", "Enter a vendor name."), "error");
            return null;
        }
        return request;
    }

    function editValue(row, field) {
        const input = row.querySelector(`[data-vendor-edit="${field}"]`);
        return input ? input.value.trim() : "";
    }

    async function apiFetch(path, options) {
        const token = window.financeAuth && window.financeAuth.getToken();
        if (!token) {
            if (window.financeAuth) {
                window.financeAuth.handleUnauthorized();
            }
            throw new Error(t("authenticationRequired", "Authentication is required."));
        }
        const response = await fetch(path, {
            ...options,
            headers: {
                "Authorization": `Bearer ${token}`,
                "Content-Type": "application/json",
                ...(options && options.headers ? options.headers : {})
            }
        });
        const contentType = response.headers.get("content-type") || "";
        const body = contentType.includes("application/json") ? await response.json() : null;
        if (response.status === 401) {
            window.financeAuth.handleUnauthorized();
            throw new Error(t("authenticationExpired", "Authentication expired"));
        }
        if (!response.ok) {
            throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
        }
        return body;
    }

    function setStatus(message, type) {
        statusText.textContent = message || "";
        statusText.classList.toggle("is-error", type === "error");
        statusText.classList.toggle("is-success", type === "success");
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function escapeHtml(value) {
        return String(value == null ? "" : value)
                .replace(/&/g, "&amp;")
                .replace(/</g, "&lt;")
                .replace(/>/g, "&gt;")
                .replace(/"/g, "&quot;")
                .replace(/'/g, "&#039;");
    }
})();

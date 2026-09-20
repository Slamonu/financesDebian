(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const refreshButton = document.getElementById("refreshProducts");
    const form = document.getElementById("productForm");
    const statusText = document.getElementById("productsStatus");
    const summary = document.getElementById("productsSummary");
    const categorySelect = document.getElementById("productCategorySelect");
    const unitSelect = document.getElementById("productUnitSelect");
    const tableBody = document.getElementById("productsTableBody");
    let categories = [];
    let units = [];
    let products = [];

    if (!form || !tableBody) {
        return;
    }

    refreshButton.addEventListener("click", refreshProducts);
    form.addEventListener("submit", createProduct);
    refreshProducts();

    async function refreshProducts() {
        try {
            const [categoryData, unitData, productData] = await Promise.all([
                apiFetch("/api/categories?type=EXPENSE"),
                apiFetch("/api/units"),
                apiFetch("/api/products")
            ]);
            categories = Array.isArray(categoryData) ? categoryData : [];
            units = Array.isArray(unitData) ? unitData : [];
            products = Array.isArray(productData) ? productData : [];
            populateReferenceSelects();
            renderProducts();
            setStatus(t("productsLoaded", "Products loaded."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    async function createProduct(event) {
        event.preventDefault();
        const request = requestFromForm(new FormData(form));
        if (!request) {
            return;
        }
        try {
            await apiFetch("/api/products", {
                method: "POST",
                body: JSON.stringify(request)
            });
            form.reset();
            await refreshProducts();
            setStatus(t("productCreated", "Product created."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function renderProducts() {
        if (!products.length) {
            tableBody.innerHTML = `<tr><td colspan="6">${escapeHtml(t("productsNoProducts", "No products stored yet."))}</td></tr>`;
            summary.textContent = t("productsNoProducts", "No products stored yet.");
            return;
        }
        summary.textContent = t("productsCount", "{count} product(s) stored.").replace("{count}", products.length);
        tableBody.innerHTML = products.map(product => `
            <tr data-product-id="${escapeHtml(product.id)}">
                <td>
                    <input class="inline-input" data-product-edit="name" type="text" maxlength="255" value="${escapeHtml(product.name)}" aria-label="${escapeHtml(t("productName", "Product name"))}">
                </td>
                <td>${selectHtml("categoryId", categories, product.categoryId, categoryLabel)}</td>
                <td>${selectHtml("unitId", units, product.unitId, unit => unit.name || "")}</td>
                <td>
                    <input class="inline-input" data-product-edit="defaultUnitPrice" type="number" min="0.0001" step="0.0001" value="${escapeHtml(product.defaultUnitPrice == null ? "" : product.defaultUnitPrice)}" aria-label="${escapeHtml(t("productDefaultUnitPrice", "Default unit price"))}">
                </td>
                <td>
                    <input class="inline-input" data-product-edit="notes" type="text" maxlength="255" value="${escapeHtml(product.notes || "")}" aria-label="${escapeHtml(t("productNotes", "Notes"))}">
                </td>
                <td class="actions-column">
                    <div class="table-action-row">
                        <button class="secondary-action compact-action" type="button" data-product-save>${escapeHtml(t("productSave", "Save"))}</button>
                        <button class="danger-action compact-action" type="button" data-product-delete>${escapeHtml(t("productDelete", "Delete"))}</button>
                    </div>
                </td>
            </tr>
        `).join("");
        tableBody.querySelectorAll("[data-product-save]").forEach(button => {
            button.addEventListener("click", updateProduct);
        });
        tableBody.querySelectorAll("[data-product-delete]").forEach(button => {
            button.addEventListener("click", deleteProduct);
        });
    }

    async function updateProduct(event) {
        const row = event.currentTarget.closest("tr");
        const request = requestFromRow(row);
        if (!request) {
            return;
        }
        try {
            await apiFetch(`/api/products/${encodeURIComponent(row.dataset.productId)}`, {
                method: "PUT",
                body: JSON.stringify(request)
            });
            await refreshProducts();
            setStatus(t("productUpdated", "Product updated."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    async function deleteProduct(event) {
        const row = event.currentTarget.closest("tr");
        try {
            await apiFetch(`/api/products/${encodeURIComponent(row.dataset.productId)}`, {
                method: "DELETE"
            });
            await refreshProducts();
            setStatus(t("productDeleted", "Product deleted."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function requestFromForm(formData) {
        return normalizeRequest({
            name: String(formData.get("name") || ""),
            categoryId: numberOrNull(formData.get("categoryId")),
            unitId: numberOrNull(formData.get("unitId")),
            defaultUnitPrice: numberOrNull(formData.get("defaultUnitPrice")),
            notes: String(formData.get("notes") || "")
        });
    }

    function requestFromRow(row) {
        return normalizeRequest({
            name: editValue(row, "name"),
            categoryId: numberOrNull(editValue(row, "categoryId")),
            unitId: numberOrNull(editValue(row, "unitId")),
            defaultUnitPrice: numberOrNull(editValue(row, "defaultUnitPrice")),
            notes: editValue(row, "notes")
        });
    }

    function normalizeRequest(request) {
        request.name = String(request.name || "").trim();
        request.notes = String(request.notes || "").trim();
        if (!request.name) {
            setStatus(t("productNameRequired", "Enter a product name."), "error");
            return null;
        }
        if (!request.categoryId) {
            setStatus(t("productCategoryRequired", "Select a category."), "error");
            return null;
        }
        if (!request.unitId) {
            setStatus(t("productUnitRequired", "Select a unit."), "error");
            return null;
        }
        return request;
    }

    function populateReferenceSelects() {
        populateSelect(categorySelect, categories, t("categorySelectPlaceholder", "Select a category"), categoryLabel);
        populateSelect(unitSelect, units, t("invoiceProductsSelectUnit", "Select unit"), unit => unit.name || "");
    }

    function populateSelect(select, values, placeholder, labelFactory) {
        if (!select) {
            return;
        }
        const selectedValue = select.value;
        select.innerHTML = `<option value="">${escapeHtml(placeholder)}</option>`;
        [...values].sort((first, second) => String(labelFactory(first)).localeCompare(String(labelFactory(second)), i18n.locale || "en"))
                .forEach(value => {
                    const option = document.createElement("option");
                    option.value = value.id;
                    option.textContent = labelFactory(value);
                    select.appendChild(option);
                });
        if (values.some(value => String(value.id) === selectedValue)) {
            select.value = selectedValue;
        }
    }

    function selectHtml(field, values, selectedId, labelFactory) {
        return `
            <select data-product-edit="${escapeHtml(field)}" aria-label="${escapeHtml(field)}">
                ${values.map(value => {
                    const selected = String(value.id) === String(selectedId) ? " selected" : "";
                    return `<option value="${escapeHtml(value.id)}"${selected}>${escapeHtml(labelFactory(value))}</option>`;
                }).join("")}
            </select>
        `;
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

    function categoryLabel(category) {
        return category.categoryPath || category.name || "";
    }

    function editValue(row, field) {
        const input = row.querySelector(`[data-product-edit="${field}"]`);
        return input ? input.value.trim() : "";
    }

    function numberOrNull(value) {
        if (value === null || value === "") {
            return null;
        }
        const number = Number(String(value).replace(",", "."));
        return Number.isFinite(number) ? number : null;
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

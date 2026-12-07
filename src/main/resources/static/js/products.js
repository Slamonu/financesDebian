(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const refreshButton = document.getElementById("refreshProducts");
    const toggleFormButton = document.getElementById("toggleProductForm");
    const cancelFormButton = document.getElementById("cancelProductForm");
    const formPanel = document.getElementById("productFormPanel");
    const form = document.getElementById("productForm");
    const searchForm = document.getElementById("productSearchForm");
    const searchInput = document.getElementById("productSearchQuery");
    const filterUnitSelect = document.getElementById("productFilterUnitSelect");
    const filterVendorSelect = document.getElementById("productFilterVendorSelect");
    const statusText = document.getElementById("productsStatus");
    const summary = document.getElementById("productsSummary");
    const unitSelect = document.getElementById("productUnitSelect");
    const tableBody = document.getElementById("productsTableBody");
    const pickerFactory = window.FinanceCategoryPicker;
    let categories = [];
    let units = [];
    let products = [];
    const editingIds = new Set();
    const sortState = {key: "name", direction: "asc"};
    const collator = new Intl.Collator(i18n.locale || "pt", {sensitivity: "base", numeric: true});

    if (!form || !tableBody || !pickerFactory) {
        return;
    }

    const formCategoryPicker = pickerFactory.create({
        name: "categoryId",
        ariaLabel: t("productCategory", "Category")
    });
    document.getElementById("productCategoryPicker").appendChild(formCategoryPicker.element);

    const filterCategoryPicker = pickerFactory.create({
        allowAll: true,
        allLabel: t("categoryPickerAll", "All categories"),
        ariaLabel: t("productFilterCategory", "Filter by category"),
        onChange: renderProducts
    });
    document.getElementById("productFilterCategoryPicker").appendChild(filterCategoryPicker.element);

    refreshButton.addEventListener("click", refreshProducts);
    toggleFormButton.addEventListener("click", () => setFormVisible(formPanel.hidden));
    cancelFormButton.addEventListener("click", () => setFormVisible(false));
    form.addEventListener("submit", createProduct);
    searchForm.addEventListener("submit", event => event.preventDefault());
    searchInput.addEventListener("input", renderProducts);
    filterUnitSelect.addEventListener("change", renderProducts);
    filterVendorSelect.addEventListener("change", renderProducts);
    searchForm.addEventListener("reset", () => {
        filterCategoryPicker.setValue("");
        window.setTimeout(renderProducts, 0);
    });
    document.querySelectorAll("[data-sort-key]").forEach(button => {
        button.addEventListener("click", () => {
            const key = button.dataset.sortKey;
            sortState.direction = sortState.key === key && sortState.direction === "asc" ? "desc" : "asc";
            sortState.key = key;
            renderProducts();
        });
    });
    refreshProducts();

    function setFormVisible(visible) {
        formPanel.hidden = !visible;
        toggleFormButton.setAttribute("aria-expanded", String(visible));
        toggleFormButton.textContent = visible ? t("productHideForm", "Close new product") : t("productShowForm", "New product");
        if (visible) {
            document.getElementById("productName").focus();
        } else {
            form.reset();
            formCategoryPicker.setValue("");
        }
    }

    async function refreshProducts() {
        try {
            const [categoryData, unitData, productData] = await Promise.all([
                apiFetch("/api/categories?type=EXPENSE"),
                apiFetch("/api/units"),
                apiFetch("/api/products")
            ]);
            categories = (Array.isArray(categoryData) ? categoryData : []).filter(category => !category.type || category.type === "EXPENSE");
            units = Array.isArray(unitData) ? unitData : [];
            products = Array.isArray(productData) ? productData : [];
            formCategoryPicker.setCategories(categories);
            filterCategoryPicker.setCategories(categories);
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
            const created = await apiFetch("/api/products", {
                method: "POST",
                body: JSON.stringify(request)
            });
            setFormVisible(false);
            await refreshProducts();
            revealProduct(created && created.id);
            setStatus(t("productCreated", "Product created."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    /** A product you add shows up in the table (#98): a search or filter that would hide it is cleared. */
    function revealProduct(productId) {
        if (productId === null || productId === undefined) {
            return;
        }
        const id = String(productId);
        if (!filteredProducts().some(product => String(product.id) === id)) {
            searchInput.value = "";
            filterCategoryPicker.setValue("");
            filterUnitSelect.value = "";
            filterVendorSelect.value = "";
            renderProducts();
        }
        if (window.highlightNewRow) {
            window.highlightNewRow(tableBody.querySelector(`tr[data-product-id="${CSS.escape(id)}"]`));
        }
    }

    function filteredProducts() {
        const query = pickerFactory.normalize(searchInput.value);
        const categoryId = filterCategoryPicker.getValue();
        const unitId = filterUnitSelect.value;
        const vendorFilter = filterVendorSelect.value;
        const categoriesById = new Map(categories.map(category => [String(category.id), category]));
        return products.filter(product => {
            if (unitId && String(product.unitId) !== unitId) {
                return false;
            }
            if (vendorFilter && !purchasesOf(product).some(purchase => vendorKey(purchase) === vendorFilter)) {
                return false;
            }
            if (categoryId) {
                const category = categoriesById.get(String(product.categoryId));
                const inCategory = String(product.categoryId) === categoryId
                        || (category && String(category.parentCategoryId) === categoryId);
                if (!inCategory) {
                    return false;
                }
            }
            if (query) {
                const haystack = pickerFactory.normalize([product.name, product.notes, product.categoryPath, product.unitName,
                    ...purchasesOf(product).map(purchase => purchase.vendorName)].join(" "));
                return query.split(/\s+/).every(term => haystack.includes(term));
            }
            return true;
        });
    }

    function renderProducts() {
        if (!products.length) {
            tableBody.innerHTML = `<tr><td colspan="6">${escapeHtml(t("productsNoProducts", "No products stored yet."))}</td></tr>`;
            summary.textContent = t("productsNoProducts", "No products stored yet.");
            return;
        }
        const visible = sortProducts(filteredProducts());
        updateSortHeaders();
        summary.textContent = visible.length === products.length
                ? t("productsCount", "{count} product(s) stored.").replace("{count}", products.length)
                : t("productsFilteredCount", "Showing {shown} of {count} product(s).")
                        .replace("{shown}", visible.length)
                        .replace("{count}", products.length);
        if (!visible.length) {
            tableBody.innerHTML = `<tr><td colspan="6">${escapeHtml(t("productsNoMatches", "No products match the search."))}</td></tr>`;
            return;
        }
        tableBody.innerHTML = visible.map(product => productRowHtml(product, editingIds.has(String(product.id)))).join("");
        tableBody.querySelectorAll("tr[data-product-id]").forEach(row => {
            wireProductRow(row, visible.find(item => String(item.id) === row.dataset.productId));
        });
    }

    /**
     * Sorts by the active column. Products without a value for that column (no price, never bought)
     * always go last, whatever the direction.
     */
    function sortProducts(list) {
        const valueOf = sortValueGetters[sortState.key] || sortValueGetters.name;
        const factor = sortState.direction === "desc" ? -1 : 1;
        return [...list].sort((first, second) => {
            const a = valueOf(first);
            const b = valueOf(second);
            if (a == null && b == null) {
                return collator.compare(first.name || "", second.name || "");
            }
            if (a == null) {
                return 1;
            }
            if (b == null) {
                return -1;
            }
            const result = typeof a === "number" ? a - b : collator.compare(a, b);
            return result !== 0 ? result * factor : collator.compare(first.name || "", second.name || "");
        });
    }

    const sortValueGetters = {
        name: product => product.name || "",
        category: product => product.categoryPath || product.categoryName || "",
        price: product => product.defaultUnitPrice == null ? null : Number(product.defaultUnitPrice),
        vendor: product => {
            const latest = purchasesOf(product)[0];
            return latest ? vendorName(latest) : null;
        }
    };

    function updateSortHeaders() {
        document.querySelectorAll("[data-sort-column]").forEach(header => {
            const active = header.dataset.sortColumn === sortState.key;
            header.setAttribute("aria-sort", active ? (sortState.direction === "asc" ? "ascending" : "descending") : "none");
            header.classList.toggle("is-sorted", active);
        });
    }

    function productRowHtml(product, editing) {
        if (!editing) {
            const price = product.defaultUnitPrice == null ? "-" : formatMoney(product.defaultUnitPrice);
            return `
            <tr data-product-id="${escapeHtml(product.id)}" class="product-row is-readonly">
                <td><strong>${escapeHtml(product.name)}</strong></td>
                <td>${escapeHtml(String(product.categoryPath || "-").replace(/\s*\/\s*/g, " › "))}</td>
                <td>${escapeHtml(product.unitName || "-")}</td>
                <td>${escapeHtml(price)}</td>
                <td class="product-bought-at-cell">${boughtAtHtml(product)}</td>
                <td class="actions-column">
                    <div class="table-action-row">
                        <button class="secondary-action compact-action" type="button" data-product-edit-start>${escapeHtml(t("productEdit", "Edit"))}</button>
                        <button class="danger-action compact-action" type="button" data-product-delete>${escapeHtml(t("productDelete", "Delete"))}</button>
                    </div>
                </td>
            </tr>`;
        }
        return `
            <tr data-product-id="${escapeHtml(product.id)}" class="product-row is-editing">
                <td>
                    <input class="inline-input" data-product-edit="name" type="text" maxlength="255" value="${escapeHtml(product.name)}" aria-label="${escapeHtml(t("productName", "Product name"))}">
                </td>
                <td class="product-category-cell" data-category-picker-slot></td>
                <td>${selectHtml("unitId", units, product.unitId, unit => unit.name || "")}</td>
                <td>
                    <input class="inline-input" data-product-edit="defaultUnitPrice" type="number" min="0.0001" step="0.0001" value="${escapeHtml(product.defaultUnitPrice == null ? "" : product.defaultUnitPrice)}" aria-label="${escapeHtml(t("productDefaultUnitPrice", "Default unit price"))}">
                </td>
                <td class="product-bought-at-cell">${boughtAtHtml(product)}</td>
                <td class="actions-column">
                    <div class="table-action-row">
                        <button class="primary-action compact-action" type="button" data-product-save>${escapeHtml(t("productSave", "Save"))}</button>
                        <button class="secondary-action compact-action" type="button" data-product-edit-cancel>${escapeHtml(t("productCancelEdit", "Cancel"))}</button>
                    </div>
                </td>
            </tr>`;
    }

    function wireProductRow(row, product) {
        if (!product) {
            return;
        }
        const id = String(product.id);
        if (editingIds.has(id)) {
            const picker = pickerFactory.create({
                categories,
                value: product.categoryId,
                dataset: {productEdit: "categoryId"},
                ariaLabel: t("productCategory", "Category"),
                compact: true
            });
            row.querySelector("[data-category-picker-slot]").appendChild(picker.element);
            row.querySelector("[data-product-save]").addEventListener("click", updateProduct);
            row.querySelector("[data-product-edit-cancel]").addEventListener("click", () => setRowEditing(row, product, false));
            const nameInput = row.querySelector('[data-product-edit="name"]');
            row.addEventListener("keydown", event => {
                if (event.target.closest(".category-picker")) {
                    return;
                }
                if (event.key === "Escape") {
                    setRowEditing(row, product, false);
                }
                if (event.key === "Enter" && event.target.matches("input")) {
                    event.preventDefault();
                    row.querySelector("[data-product-save]").click();
                }
            });
            return nameInput;
        }
        row.querySelector("[data-product-edit-start]").addEventListener("click", () => setRowEditing(row, product, true));
        row.querySelector("[data-product-delete]").addEventListener("click", deleteProduct);
        return null;
    }

    function setRowEditing(row, product, editing) {
        const id = String(product.id);
        if (editing) {
            editingIds.add(id);
        } else {
            editingIds.delete(id);
        }
        const template = document.createElement("tbody");
        template.innerHTML = productRowHtml(product, editing);
        const newRow = template.firstElementChild;
        row.replaceWith(newRow);
        const focusTarget = wireProductRow(newRow, product);
        if (focusTarget) {
            focusTarget.focus();
        } else {
            const editButton = newRow.querySelector("[data-product-edit-start]");
            if (editButton) {
                editButton.focus();
            }
        }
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
            editingIds.delete(row.dataset.productId);
            await refreshProducts();
            setStatus(t("productUpdated", "Product updated."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    async function deleteProduct(event) {
        const row = event.currentTarget.closest("tr");
        if (!window.confirm(t("productDeleteConfirm", "Delete this product?"))) {
            return;
        }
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
        const product = products.find(item => String(item.id) === row.dataset.productId);
        return normalizeRequest({
            name: editValue(row, "name"),
            categoryId: numberOrNull(editValue(row, "categoryId")),
            unitId: numberOrNull(editValue(row, "unitId")),
            defaultUnitPrice: numberOrNull(editValue(row, "defaultUnitPrice")),
            // Notes are not shown in the list; keep the stored value when editing a row.
            notes: product && product.notes ? product.notes : ""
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
        populateSelect(unitSelect, units, t("invoiceProductsSelectUnit", "Select unit"), unit => unit.name || "");
        populateSelect(filterUnitSelect, units, t("productsAllUnits", "All units"), unit => unit.name || "");
        const vendors = new Map();
        products.forEach(product => purchasesOf(product).forEach(purchase => {
            vendors.set(vendorKey(purchase), {id: vendorKey(purchase), name: vendorName(purchase)});
        }));
        populateSelect(filterVendorSelect, [...vendors.values()], t("productsAllVendors", "All vendors"), vendor => vendor.name);
    }

    function purchasesOf(product) {
        return Array.isArray(product.purchases) ? product.purchases : [];
    }

    function vendorKey(purchase) {
        return purchase.vendorId == null ? "none" : String(purchase.vendorId);
    }

    function vendorName(purchase) {
        return purchase.vendorName || t("productsUnknownVendor", "No vendor");
    }

    function boughtAtHtml(product) {
        const purchases = purchasesOf(product);
        if (!purchases.length) {
            return `<span class="muted-text">${escapeHtml(t("productsNeverBought", "Not bought yet"))}</span>`;
        }
        return `<ul class="bought-at-list">${purchases.map(purchase => {
            const price = purchase.lastPricePaidPerUnit != null ? purchase.lastPricePaidPerUnit : purchase.lastUnitPrice;
            const unit = purchase.unit ? `/${purchase.unit}` : "";
            const discounted = purchase.lastUnitPrice != null && price != null && Number(price) < Number(purchase.lastUnitPrice);
            const details = [
                price != null ? `${formatMoney(price)}${unit}` : null,
                purchase.lastPurchaseDate || null,
                purchase.purchaseCount > 1 ? t("productsPurchaseCount", "{count} purchases").replace("{count}", purchase.purchaseCount) : null
            ].filter(Boolean).join(" · ");
            const title = discounted ? ` title="${escapeHtml(t("productsPriceAfterDiscount", "Price paid after discount; shelf price {price}").replace("{price}", formatMoney(purchase.lastUnitPrice)))}"` : "";
            return `<li${title}><strong>${escapeHtml(vendorName(purchase))}</strong><span>${escapeHtml(details)}</span></li>`;
        }).join("")}</ul>`;
    }

    function formatMoney(value) {
        const number = Number(value);
        if (!Number.isFinite(number)) {
            return "";
        }
        const decimals = Math.round(number * 100) === number * 100 ? 2 : 3;
        return new Intl.NumberFormat(i18n.locale || "pt", {style: "currency", currency: "EUR", minimumFractionDigits: 2, maximumFractionDigits: decimals}).format(number);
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

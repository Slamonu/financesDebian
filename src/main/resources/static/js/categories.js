(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const refreshButton = document.getElementById("refreshCategories");
    const statusText = document.getElementById("categoriesStatus");
    const expenseCategoryForm = document.getElementById("expenseCategoryForm");
    const incomeCategoryForm = document.getElementById("incomeCategoryForm");
    const unitForm = document.getElementById("unitForm");
    const categoriesSearchInput = document.getElementById("categoriesSearchInput");
    const expenseParentCategorySelect = document.getElementById("expenseParentCategorySelect");
    const incomeParentCategorySelect = document.getElementById("incomeParentCategorySelect");
    const expenseCategoriesTableBody = document.getElementById("expenseCategoriesTableBody");
    const incomeCategoriesTableBody = document.getElementById("incomeCategoriesTableBody");
    const unitsTableBody = document.getElementById("unitsTableBody");
    let loadedFromOfflineCache = false;
    let loadedCategories = [];
    let loadedUnits = [];
    // Rows are read-only until their Edit button is clicked. Keys look like "category:12" or "unit:3".
    const editingKeys = new Set();

    function init() {
        if (!window.financeAuth.getToken()) {
            return;
        }

        if (refreshButton) {
            refreshButton.addEventListener("click", refreshReferenceData);
        }
        if (expenseCategoryForm) {
            expenseCategoryForm.addEventListener("submit", createCategory);
        }
        if (incomeCategoryForm) {
            incomeCategoryForm.addEventListener("submit", createCategory);
        }
        if (unitForm) {
            unitForm.addEventListener("submit", createUnit);
        }
        if (categoriesSearchInput) {
            categoriesSearchInput.addEventListener("input", renderCategories);
        }

        refreshReferenceData();
    }

    async function refreshReferenceData() {
        try {
            loadedFromOfflineCache = false;
            const [categories, units] = await Promise.all([
                apiFetch("/api/categories"),
                apiFetch("/api/units")
            ]);
            loadedCategories = categories;
            loadedUnits = units;
            populateParentCategorySelect(
                expenseParentCategorySelect,
                categories.filter(category => category.type === "EXPENSE")
            );
            populateParentCategorySelect(
                incomeParentCategorySelect,
                categories.filter(category => category.type === "INCOME")
            );
            renderCategories();
            setStatus(
                loadedFromOfflineCache
                    ? t("offlineCachedRecords", "Offline. Showing cached records.")
                    : t("categoriesLoaded", "Categories loaded."),
                "success"
            );
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    /** A category or unit you add shows up in its table (#98): a search that would hide it is cleared. */
    function revealReferenceRow(created, rowSelector) {
        if (!created || created.id === undefined || created.id === null) {
            return;
        }
        let row = document.querySelector(rowSelector);
        if (!row && categoriesSearchInput && categoriesSearchInput.value) {
            categoriesSearchInput.value = "";
            renderCategories();
            row = document.querySelector(rowSelector);
        }
        if (window.highlightNewRow) {
            window.highlightNewRow(row);
        }
    }

    function renderCategories() {
        const filteredCategories = filterCategories(loadedCategories);
        renderCategoryRows(
            expenseCategoriesTableBody,
            filteredCategories.filter(category => category.type === "EXPENSE"),
            "EXPENSE"
        );
        renderCategoryRows(
            incomeCategoriesTableBody,
            filteredCategories.filter(category => category.type === "INCOME"),
            "INCOME"
        );
        renderUnitRows(unitsMatchingSearch(loadedUnits));
    }

    function filterCategories(categories) {
        const query = String(categoriesSearchInput ? categoriesSearchInput.value : "").trim().toLowerCase();
        if (!query) {
            return categories;
        }

        return categories.filter(category => {
            const searchableText = [
                category.name,
                category.parentCategoryName,
                category.categoryPath
            ].join(" ").toLowerCase();
            return searchableText.includes(query);
        });
    }

    async function createCategory(event) {
        event.preventDefault();

        const form = event.currentTarget;
        const formData = new FormData(form);
        const name = String(formData.get("name") || "").trim();
        const parentCategoryId = numberOrNull(formData.get("parentCategoryId"));
        const excludedFromCharts = formData.get("excludedFromCharts") === "on";
        if (!name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        try {
            const created = await apiFetch("/api/categories", {
                method: "POST",
                body: JSON.stringify({
                    name: name,
                    type: form.dataset.categoryType,
                    parentCategoryId: parentCategoryId,
                    excludedFromCharts: excludedFromCharts
                })
            });
            form.reset();
            await refreshReferenceData();
            revealReferenceRow(created, `tr[data-category-id="${created ? CSS.escape(String(created.id)) : ""}"]`);
            setStatus(t("categoryCreated", "Category created."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function createUnit(event) {
        event.preventDefault();

        const form = event.currentTarget;
        const formData = new FormData(form);
        const name = String(formData.get("name") || "").trim();
        if (!name) {
            setStatus(t("unitRequired", "Enter a unit."), "error");
            return;
        }

        try {
            const created = await apiFetch("/api/units", {
                method: "POST",
                body: JSON.stringify({name})
            });
            form.reset();
            await refreshReferenceData();
            revealReferenceRow(created, `tr[data-unit-id="${created ? CSS.escape(String(created.id)) : ""}"]`);
            setStatus(t("unitCreated", "Unit created."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function renderCategoryRows(tableBody, categories, type) {
        if (!tableBody) {
            return;
        }

        if (!categories.length) {
            tableBody.innerHTML = `<tr><td colspan="3">${escapeHtml(t("noRecords", "No records."))}</td></tr>`;
            return;
        }

        tableBody.innerHTML = [...categories].sort(compareCategories).map(category => {
            const editing = editingKeys.has(categoryKey(category.id));
            return `
            <tr data-category-id="${category.id}" data-category-type="${type}" data-parent-category-id="${category.parentCategoryId || ""}"${editing ? ' class="is-editing"' : ""}>
                <td>${escapeHtml(category.parentCategoryName || "")}</td>
                <td>
                    ${editing
                        ? `<input class="inline-input" type="text" maxlength="100" value="${escapeHtml(category.name)}" aria-label="${escapeHtml(t("categoryName", "Category name"))}" data-category-name>
                        <label class="check-control inline-check">
                            <input type="checkbox" data-category-excluded-input${category.excludedFromCharts ? " checked" : ""}>
                            <span>${escapeHtml(t("categoryExcludedFromCharts", "Leave out of charts"))}</span>
                        </label>`
                        : `<span data-category-name-text>${escapeHtml(category.name)}</span>${category.excludedFromCharts
                            ? `<span class="category-flag" data-category-excluded>${escapeHtml(t("categoryNotInCharts", "Not in charts"))}</span>`
                            : ""}`}
                </td>
                <td class="actions-column">
                    <div class="table-action-row">
                        ${editing
                            ? `<button class="secondary-action compact-action" type="button" data-category-save>${escapeHtml(t("categorySave", "Save"))}</button>
                        <button class="secondary-action compact-action" type="button" data-category-cancel>${escapeHtml(t("recordCancel", "Cancel"))}</button>`
                            : `<button class="secondary-action compact-action" type="button" data-category-edit>${escapeHtml(t("recordEdit", "Edit"))}</button>`}
                        <button class="danger-action compact-action" type="button" data-category-delete>${escapeHtml(t("categoryDelete", "Delete"))}</button>
                    </div>
                </td>
            </tr>
        `;
        }).join("");

        tableBody.querySelectorAll("[data-category-edit]").forEach(button => {
            button.addEventListener("click", event => {
                startEditing(categoryKey(event.currentTarget.closest("tr").dataset.categoryId));
            });
        });
        tableBody.querySelectorAll("[data-category-cancel]").forEach(button => {
            button.addEventListener("click", event => {
                stopEditing(categoryKey(event.currentTarget.closest("tr").dataset.categoryId));
            });
        });
        tableBody.querySelectorAll("[data-category-save]").forEach(button => {
            button.addEventListener("click", updateCategory);
        });
        tableBody.querySelectorAll("[data-category-delete]").forEach(button => {
            button.addEventListener("click", deleteCategory);
        });
        tableBody.querySelectorAll("[data-category-name]").forEach(input => {
            input.addEventListener("keydown", event => {
                const row = event.currentTarget.closest("tr");
                handleEditKeys(event, categoryKey(row.dataset.categoryId), row.querySelector("[data-category-save]"));
            });
        });
    }

    async function updateCategory(event) {
        const row = event.currentTarget.closest("tr");
        const input = row.querySelector("[data-category-name]");
        const name = input.value.trim();
        if (!name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        try {
            await apiFetch(`/api/categories/${row.dataset.categoryId}`, {
                method: "PUT",
                body: JSON.stringify({
                    name: name,
                    type: row.dataset.categoryType,
                    parentCategoryId: numberOrNull(row.dataset.parentCategoryId),
                    excludedFromCharts: Boolean(row.querySelector("[data-category-excluded-input]")?.checked)
                })
            });
            editingKeys.delete(categoryKey(row.dataset.categoryId));
            await refreshReferenceData();
            setStatus(t("categoryUpdated", "Category updated."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function renderUnitRows(units) {
        if (!unitsTableBody) {
            return;
        }

        if (!units.length) {
            unitsTableBody.innerHTML = `<tr><td colspan="2">${escapeHtml(t("noRecords", "No records."))}</td></tr>`;
            return;
        }

        unitsTableBody.innerHTML = [...units].sort(compareUnits).map(unit => {
            const editing = editingKeys.has(unitKey(unit.id));
            return `
            <tr data-unit-id="${unit.id}"${editing ? ' class="is-editing"' : ""}>
                <td>
                    ${editing
                        ? `<input class="inline-input" type="text" maxlength="50" value="${escapeHtml(unit.name)}" aria-label="${escapeHtml(t("unitName", "Unit"))}" data-unit-name>`
                        : `<span data-unit-name-text>${escapeHtml(unit.name)}</span>`}
                </td>
                <td class="actions-column">
                    <div class="table-action-row">
                        ${editing
                            ? `<button class="secondary-action compact-action" type="button" data-unit-save>${escapeHtml(t("unitSave", "Save"))}</button>
                        <button class="secondary-action compact-action" type="button" data-unit-cancel>${escapeHtml(t("recordCancel", "Cancel"))}</button>`
                            : `<button class="secondary-action compact-action" type="button" data-unit-edit>${escapeHtml(t("recordEdit", "Edit"))}</button>`}
                        <button class="danger-action compact-action" type="button" data-unit-delete>${escapeHtml(t("unitDelete", "Delete"))}</button>
                    </div>
                </td>
            </tr>
        `;
        }).join("");

        unitsTableBody.querySelectorAll("[data-unit-edit]").forEach(button => {
            button.addEventListener("click", event => {
                startEditing(unitKey(event.currentTarget.closest("tr").dataset.unitId));
            });
        });
        unitsTableBody.querySelectorAll("[data-unit-cancel]").forEach(button => {
            button.addEventListener("click", event => {
                stopEditing(unitKey(event.currentTarget.closest("tr").dataset.unitId));
            });
        });
        unitsTableBody.querySelectorAll("[data-unit-save]").forEach(button => {
            button.addEventListener("click", updateUnit);
        });
        unitsTableBody.querySelectorAll("[data-unit-delete]").forEach(button => {
            button.addEventListener("click", deleteUnit);
        });
        unitsTableBody.querySelectorAll("[data-unit-name]").forEach(input => {
            input.addEventListener("keydown", event => {
                const row = event.currentTarget.closest("tr");
                handleEditKeys(event, unitKey(row.dataset.unitId), row.querySelector("[data-unit-save]"));
            });
        });
    }

    function categoryKey(id) {
        return `category:${id}`;
    }

    function unitKey(id) {
        return `unit:${id}`;
    }

    function startEditing(key) {
        editingKeys.add(key);
        renderCategories();
        const [kind, id] = key.split(":");
        const selector = kind === "unit"
            ? `tr[data-unit-id="${id}"] [data-unit-name]`
            : `tr[data-category-id="${id}"] [data-category-name]`;
        const input = document.querySelector(selector);
        if (input) {
            input.focus();
            input.select();
        }
    }

    function stopEditing(key) {
        editingKeys.delete(key);
        renderCategories();
    }

    function handleEditKeys(event, key, saveButton) {
        if (event.key === "Enter") {
            event.preventDefault();
            if (saveButton) {
                saveButton.click();
            }
        } else if (event.key === "Escape") {
            event.preventDefault();
            stopEditing(key);
        }
    }

    async function updateUnit(event) {
        const row = event.currentTarget.closest("tr");
        const input = row.querySelector("[data-unit-name]");
        const name = input.value.trim();
        if (!name) {
            setStatus(t("unitRequired", "Enter a unit."), "error");
            return;
        }

        try {
            await apiFetch(`/api/units/${row.dataset.unitId}`, {
                method: "PUT",
                body: JSON.stringify({name})
            });
            editingKeys.delete(unitKey(row.dataset.unitId));
            await refreshReferenceData();
            setStatus(t("unitUpdated", "Unit updated."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function populateParentCategorySelect(select, categories) {
        if (!select) {
            return;
        }

        const selectedValue = select.value;
        const parentCategories = categories
            .filter(category => !category.parentCategoryId)
            .sort(compareCategories);
        select.innerHTML = `<option value="">${escapeHtml(t("categoryNoParent", "Main category"))}</option>`;
        parentCategories.forEach(category => {
            const option = document.createElement("option");
            option.value = category.id;
            option.textContent = category.name;
            select.appendChild(option);
        });
        if (parentCategories.some(category => String(category.id) === selectedValue)) {
            select.value = selectedValue;
        }
    }

    function compareCategories(first, second) {
        const parentComparison = String(first.parentCategoryName || "").localeCompare(
            String(second.parentCategoryName || ""),
            i18n.locale || "en"
        );
        if (parentComparison !== 0) {
            return parentComparison;
        }
        return String(first.name || "").localeCompare(String(second.name || ""), i18n.locale || "en");
    }

    function compareUnits(first, second) {
        return String(first.name || "").localeCompare(String(second.name || ""), i18n.locale || "en");
    }

    function unitsMatchingSearch(units) {
        const query = String(categoriesSearchInput ? categoriesSearchInput.value : "").trim().toLowerCase();
        if (!query) {
            return units;
        }
        return units.filter(unit => String(unit.name || "").toLowerCase().includes(query));
    }

    function numberOrNull(value) {
        if (value === null || value === "") {
            return null;
        }
        const number = Number(value);
        return Number.isFinite(number) ? number : null;
    }

    async function deleteCategory(event) {
        const row = event.currentTarget.closest("tr");
        try {
            await apiFetch(`/api/categories/${row.dataset.categoryId}`, {
                method: "DELETE"
            });
            await refreshReferenceData();
            setStatus(t("categoryDeleted", "Category deleted."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function deleteUnit(event) {
        const row = event.currentTarget.closest("tr");
        try {
            await apiFetch(`/api/units/${row.dataset.unitId}`, {
                method: "DELETE"
            });
            await refreshReferenceData();
            setStatus(t("unitDeleted", "Unit deleted."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function apiFetch(path, options) {
        const response = await fetch(path, {
            ...options,
            headers: {
                "Authorization": `Bearer ${window.financeAuth.getToken()}`,
                "Content-Type": "application/json",
                ...(options && options.headers ? options.headers : {})
            }
        });

        const contentType = response.headers.get("content-type") || "";
        const body = contentType.includes("application/json") ? await response.json() : null;
        if (response.headers.get("X-My-Wallet-Offline") === "true") {
            loadedFromOfflineCache = true;
        }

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
        if (!statusText) {
            return;
        }

        statusText.textContent = message;
        statusText.classList.toggle("is-error", type === "error");
        statusText.classList.toggle("is-success", type === "success");
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function escapeHtml(value) {
        return String(value)
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll('"', "&quot;")
            .replaceAll("'", "&#039;");
    }

    init();
})();

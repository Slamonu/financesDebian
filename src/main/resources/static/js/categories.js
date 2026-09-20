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
        if (!name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        try {
            await apiFetch("/api/categories", {
                method: "POST",
                body: JSON.stringify({
                    name: name,
                    type: form.dataset.categoryType,
                    parentCategoryId: parentCategoryId
                })
            });
            form.reset();
            await refreshReferenceData();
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
            await apiFetch("/api/units", {
                method: "POST",
                body: JSON.stringify({name})
            });
            form.reset();
            await refreshReferenceData();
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

        tableBody.innerHTML = [...categories].sort(compareCategories).map(category => `
            <tr data-category-id="${category.id}" data-category-type="${type}" data-parent-category-id="${category.parentCategoryId || ""}">
                <td>${escapeHtml(category.parentCategoryName || "")}</td>
                <td>
                    <input class="inline-input" type="text" maxlength="100" value="${escapeHtml(category.name)}" aria-label="${escapeHtml(t("categoryName", "Category name"))}">
                </td>
                <td>
                    <div class="table-action-row">
                        <button class="secondary-action" type="button" data-category-save>${escapeHtml(t("categorySave", "Save"))}</button>
                        <button class="danger-action" type="button" data-category-delete>${escapeHtml(t("categoryDelete", "Delete"))}</button>
                    </div>
                </td>
            </tr>
        `).join("");

        tableBody.querySelectorAll("[data-category-save]").forEach(button => {
            button.addEventListener("click", updateCategory);
        });
        tableBody.querySelectorAll("[data-category-delete]").forEach(button => {
            button.addEventListener("click", deleteCategory);
        });
    }

    async function updateCategory(event) {
        const row = event.currentTarget.closest("tr");
        const input = row.querySelector("input");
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
                    parentCategoryId: numberOrNull(row.dataset.parentCategoryId)
                })
            });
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

        unitsTableBody.innerHTML = [...units].sort(compareUnits).map(unit => `
            <tr data-unit-id="${unit.id}">
                <td>
                    <input class="inline-input" type="text" maxlength="50" value="${escapeHtml(unit.name)}" aria-label="${escapeHtml(t("unitName", "Unit"))}">
                </td>
                <td>
                    <div class="table-action-row">
                        <button class="secondary-action" type="button" data-unit-save>${escapeHtml(t("unitSave", "Save"))}</button>
                        <button class="danger-action" type="button" data-unit-delete>${escapeHtml(t("unitDelete", "Delete"))}</button>
                    </div>
                </td>
            </tr>
        `).join("");

        unitsTableBody.querySelectorAll("[data-unit-save]").forEach(button => {
            button.addEventListener("click", updateUnit);
        });
        unitsTableBody.querySelectorAll("[data-unit-delete]").forEach(button => {
            button.addEventListener("click", deleteUnit);
        });
    }

    async function updateUnit(event) {
        const row = event.currentTarget.closest("tr");
        const input = row.querySelector("input");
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

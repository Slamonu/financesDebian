(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const refreshButton = document.getElementById("refreshCategories");
    const statusText = document.getElementById("categoriesStatus");
    const expenseCategoryForm = document.getElementById("expenseCategoryForm");
    const incomeCategoryForm = document.getElementById("incomeCategoryForm");
    const categoriesSearchInput = document.getElementById("categoriesSearchInput");
    const expenseParentCategorySelect = document.getElementById("expenseParentCategorySelect");
    const incomeParentCategorySelect = document.getElementById("incomeParentCategorySelect");
    const expenseCategoriesTableBody = document.getElementById("expenseCategoriesTableBody");
    const incomeCategoriesTableBody = document.getElementById("incomeCategoriesTableBody");
    let loadedFromOfflineCache = false;
    let loadedCategories = [];

    function init() {
        if (!window.financeAuth.getToken()) {
            return;
        }

        if (refreshButton) {
            refreshButton.addEventListener("click", loadCategories);
        }
        if (expenseCategoryForm) {
            expenseCategoryForm.addEventListener("submit", createCategory);
        }
        if (incomeCategoryForm) {
            incomeCategoryForm.addEventListener("submit", createCategory);
        }
        if (categoriesSearchInput) {
            categoriesSearchInput.addEventListener("input", renderCategories);
        }

        loadCategories();
    }

    async function loadCategories() {
        try {
            loadedFromOfflineCache = false;
            const categories = await apiFetch("/api/categories");
            loadedCategories = categories;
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
            await loadCategories();
            setStatus(t("categoryCreated", "Category created."), "success");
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
            await loadCategories();
            setStatus(t("categoryUpdated", "Category updated."), "success");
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
            await loadCategories();
            setStatus(t("categoryDeleted", "Category deleted."), "success");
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

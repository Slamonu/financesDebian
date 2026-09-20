(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const refreshButton = document.getElementById("refreshFinanceRecords");
    const statusText = document.getElementById("financeRecordsStatus");
    const expenseForm = document.getElementById("expenseForm");
    const expenseFilterForm = document.getElementById("expenseFilterForm");
    const profitForm = document.getElementById("profitForm");
    const profitFilterForm = document.getElementById("profitFilterForm");
    const transactionsTableBody = document.getElementById("transactionsTableBody");
    const expensesTableBody = document.getElementById("expensesTableBody");
    const profitsTableBody = document.getElementById("profitsTableBody");
    const expenseCategorySelect = document.getElementById("expenseCategorySelect");
    const expenseSubcategorySelect = document.getElementById("expenseSubcategorySelect");
    const profitCategorySelect = document.getElementById("profitCategorySelect");
    const profitSubcategorySelect = document.getElementById("profitSubcategorySelect");
    const expenseFilterCategorySelect = document.getElementById("expenseFilterCategorySelect");
    const expenseFilterSubcategorySelect = document.getElementById("expenseFilterSubcategorySelect");
    const profitFilterCategorySelect = document.getElementById("profitFilterCategorySelect");
    const profitFilterSubcategorySelect = document.getElementById("profitFilterSubcategorySelect");
    const totalProfits = document.getElementById("totalProfits");
    const totalExpenses = document.getElementById("totalExpenses");
    const netSavings = document.getElementById("netSavings");
    const tablePageState = {};
    let loadedFromOfflineCache = false;
    let loadedExpenses = [];
    let loadedProfits = [];
    let loadedExpenseCategories = [];
    let loadedIncomeCategories = [];

    function init() {
        if (!window.financeAuth.getToken()) {
            return;
        }

        if (refreshButton) {
            refreshButton.addEventListener("click", loadAll);
        }
        if (expenseForm) {
            expenseForm.addEventListener("submit", createExpense);
        }
        if (expenseFilterForm) {
            expenseFilterForm.addEventListener("submit", applyFilters);
            expenseFilterForm.addEventListener("reset", resetFilters);
        }
        if (expenseCategorySelect) {
            expenseCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(expenseSubcategorySelect, loadedExpenseCategories, expenseCategorySelect.value, false);
            });
        }
        if (expenseFilterCategorySelect) {
            expenseFilterCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(expenseFilterSubcategorySelect, loadedExpenseCategories, expenseFilterCategorySelect.value, true);
                resetTablePages();
                renderFilteredTables();
            });
        }
        if (profitForm) {
            profitForm.addEventListener("submit", createProfit);
        }
        if (profitFilterForm) {
            profitFilterForm.addEventListener("submit", applyFilters);
            profitFilterForm.addEventListener("reset", resetFilters);
        }
        if (profitCategorySelect) {
            profitCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(profitSubcategorySelect, loadedIncomeCategories, profitCategorySelect.value, false);
            });
        }
        if (profitFilterCategorySelect) {
            profitFilterCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(profitFilterSubcategorySelect, loadedIncomeCategories, profitFilterCategorySelect.value, true);
                resetTablePages();
                renderFilteredTables();
            });
        }
        document.querySelectorAll("[data-page-size-for]").forEach(select => {
            select.addEventListener("change", () => {
                setCurrentPage(select.dataset.pageSizeFor, 1);
                renderFilteredTables();
            });
        });
        document.querySelectorAll("[data-page-prev-for]").forEach(button => {
            button.addEventListener("click", () => {
                changePage(button.dataset.pagePrevFor, -1);
            });
        });
        document.querySelectorAll("[data-page-next-for]").forEach(button => {
            button.addEventListener("click", () => {
                changePage(button.dataset.pageNextFor, 1);
            });
        });
        document.addEventListener("click", handleRecordAction);
        loadAll();
    }

    async function loadAll() {
        try {
            loadedFromOfflineCache = false;
            const hasCharts = document.getElementById("financeChart")
                || document.getElementById("savingsChart")
                || document.getElementById("monthlyIncomeChart")
                || document.getElementById("monthlyExpenseChart");
            const needsExpenses = transactionsTableBody || expensesTableBody || totalExpenses || netSavings || hasCharts;
            const needsProfits = transactionsTableBody || profitsTableBody || totalProfits || netSavings || hasCharts;
            const needsCategories = expenseCategorySelect
                || expenseSubcategorySelect
                || expenseFilterCategorySelect
                || expenseFilterSubcategorySelect
                || profitCategorySelect
                || profitSubcategorySelect
                || profitFilterCategorySelect
                || profitFilterSubcategorySelect;
            const [expenses, profits, categories] = await Promise.all([
                needsExpenses ? apiFetch("/api/expenses") : Promise.resolve([]),
                needsProfits ? apiFetch("/api/profits") : Promise.resolve([]),
                needsCategories ? apiFetch("/api/categories") : Promise.resolve([])
            ]);
            loadedExpenses = expenses;
            loadedProfits = profits;
            loadedExpenseCategories = categories.filter(category => category.type === "EXPENSE");
            loadedIncomeCategories = categories.filter(category => category.type === "INCOME");
            populateMainCategorySelect(expenseCategorySelect, loadedExpenseCategories);
            populateSubcategorySelect(expenseSubcategorySelect, loadedExpenseCategories, valueOf(expenseCategorySelect), false);
            populateMainCategorySelect(expenseFilterCategorySelect, loadedExpenseCategories, t("categoryAllPlaceholder", "All categories"));
            populateSubcategorySelect(expenseFilterSubcategorySelect, loadedExpenseCategories, valueOf(expenseFilterCategorySelect), true);
            populateMainCategorySelect(profitCategorySelect, loadedIncomeCategories);
            populateSubcategorySelect(profitSubcategorySelect, loadedIncomeCategories, valueOf(profitCategorySelect), false);
            populateMainCategorySelect(profitFilterCategorySelect, loadedIncomeCategories, t("categoryAllPlaceholder", "All categories"));
            populateSubcategorySelect(profitFilterSubcategorySelect, loadedIncomeCategories, valueOf(profitFilterCategorySelect), true);
            renderFilteredTables();
            renderTotals(expenses, profits);
            if (window.financeCharts) {
                window.financeCharts.load();
            }
            setStatus(
                loadedFromOfflineCache
                    ? t("offlineCachedRecords", "Offline. Showing cached records.")
                    : t("recordsLoaded", "Records loaded."),
                "success"
            );
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function createExpense(event) {
        event.preventDefault();

        const formData = new FormData(expenseForm);
        const category = selectedCategory(expenseForm);
        const requestBody = {
            amount: Number(formData.get("amount")),
            date: formData.get("date"),
            category: category.name,
            description: descriptionValue(formData.get("description")),
            categoryId: category.id
        };

        if (!category.name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        try {
            await apiFetch("/api/expenses", {
                method: "POST",
                body: JSON.stringify(requestBody)
            });
            expenseForm.reset();
            setStatus(t("expenseCreated", "Expense created."), "success");
            loadAll();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function createProfit(event) {
        event.preventDefault();

        const formData = new FormData(profitForm);
        const category = selectedCategory(profitForm);
        const requestBody = {
            amount: Number(formData.get("amount")),
            date: formData.get("date"),
            category: category.name,
            description: descriptionValue(formData.get("description")),
            categoryId: category.id
        };

        if (!category.name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        try {
            await apiFetch("/api/profits", {
                method: "POST",
                body: JSON.stringify(requestBody)
            });
            profitForm.reset();
            setStatus(t("profitCreated", "Income created."), "success");
            loadAll();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function handleRecordAction(event) {
        const attachmentButton = event.target.closest("[data-invoice-attachment]");
        if (attachmentButton) {
            openInvoiceAttachment(attachmentButton);
            return;
        }

        const editButton = event.target.closest("[data-record-edit]");
        if (editButton) {
            beginEditRecord(editButton);
            return;
        }

        const saveButton = event.target.closest("[data-record-save]");
        if (saveButton) {
            saveEditedRecord(saveButton);
            return;
        }

        const cancelButton = event.target.closest("[data-record-cancel]");
        if (cancelButton) {
            renderFilteredTables();
            return;
        }

        const deleteButton = event.target.closest("[data-record-delete]");
        if (deleteButton) {
            deleteRecord(deleteButton);
        }
    }

    function beginEditRecord(button) {
        const row = button.closest("tr");
        if (!row) {
            return;
        }

        const type = row.dataset.recordType;
        const record = findLoadedRecord(type, row.dataset.recordId);
        if (!record) {
            return;
        }

        const categories = categoriesForType(type);
        const mainCategoryId = record.parentCategoryId || record.categoryId || "";
        const subcategoryId = record.parentCategoryId ? record.categoryId : "";
        const amountClass = type === "INCOME" ? "money-income" : "money-expense";

        row.classList.add("is-editing");
        row.innerHTML = `
            <td>
                <input class="inline-input" type="date" name="date" value="${escapeHtml(record.date)}" data-edit-date required>
            </td>
            <td>
                <div class="inline-edit-stack">
                    <select name="categorySelect" data-edit-category-select></select>
                    <select name="subcategorySelect" data-edit-subcategory-select></select>
                </div>
            </td>
            <td>
                <input class="inline-input" type="text" name="description" maxlength="255"
                       value="${escapeHtml(record.description || "")}" data-edit-description>
            </td>
            <td>
                <input class="inline-input ${amountClass}" type="number" name="amount" min="0.01" step="0.01"
                       value="${escapeHtml(formatAmountInput(record.amount))}" data-edit-amount required>
            </td>
            <td>
                <div class="table-action-row">
                    <button class="secondary-action" type="button" data-record-save>${escapeHtml(t("recordSave", "Save"))}</button>
                    <button class="secondary-action" type="button" data-record-cancel>${escapeHtml(t("recordCancel", "Cancel"))}</button>
                    <button class="danger-action" type="button" data-record-delete>${escapeHtml(t("recordDelete", "Delete"))}</button>
                </div>
            </td>
        `;

        const categorySelect = row.querySelector("[data-edit-category-select]");
        const subcategorySelect = row.querySelector("[data-edit-subcategory-select]");
        populateMainCategorySelect(categorySelect, categories);
        categorySelect.value = String(mainCategoryId || "");
        populateSubcategorySelect(subcategorySelect, categories, categorySelect.value, false);
        subcategorySelect.value = String(subcategoryId || "");
        categorySelect.addEventListener("change", () => {
            populateSubcategorySelect(subcategorySelect, categories, categorySelect.value, false);
        });
    }

    async function saveEditedRecord(button) {
        const row = button.closest("tr");
        if (!row) {
            return;
        }

        const category = selectedCategory(row);
        if (!category.name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        const type = row.dataset.recordType;
        const requestBody = {
            amount: Number(row.querySelector("[data-edit-amount]").value),
            date: row.querySelector("[data-edit-date]").value,
            category: category.name,
            description: descriptionValue(row.querySelector("[data-edit-description]").value),
            categoryId: category.id
        };

        try {
            await apiFetch(recordPath(type, row.dataset.recordId), {
                method: "PUT",
                body: JSON.stringify(requestBody)
            });
            setStatus(
                type === "INCOME" ? t("profitUpdated", "Income updated.") : t("expenseUpdated", "Expense updated."),
                "success"
            );
            await loadAll();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function deleteRecord(button) {
        const row = button.closest("tr");
        if (!row) {
            return;
        }

        if (!window.confirm(t("recordDeleteConfirm", "Delete this transaction?"))) {
            return;
        }

        const type = row.dataset.recordType;
        try {
            await apiFetch(recordPath(type, row.dataset.recordId), {
                method: "DELETE"
            });
            setStatus(
                type === "INCOME" ? t("profitDeleted", "Income deleted.") : t("expenseDeleted", "Expense deleted."),
                "success"
            );
            await loadAll();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function openInvoiceAttachment(button) {
        const expenseId = button.dataset.invoiceAttachment;
        if (!expenseId) {
            return;
        }
        try {
            const response = await fetch(`/api/expenses/${encodeURIComponent(expenseId)}/invoice-attachment`, {
                headers: {
                    "Authorization": `Bearer ${window.financeAuth.getToken()}`
                }
            });
            if (response.status === 401) {
                window.financeAuth.handleUnauthorized();
                throw new Error(t("authenticationExpired", "Authentication expired"));
            }
            if (!response.ok) {
                throw new Error(`${t("requestFailed", "Request failed")} ${response.status}`);
            }
            const blob = await response.blob();
            const url = URL.createObjectURL(blob);
            window.open(url, "_blank", "noopener");
            window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function applyFilters(event) {
        event.preventDefault();
        resetTablePages();
        renderFilteredTables();
        setStatus(t("filtersApplied", "Filters applied."), "success");
    }

    function resetFilters() {
        setTimeout(() => {
            populateSubcategorySelect(expenseFilterSubcategorySelect, loadedExpenseCategories, valueOf(expenseFilterCategorySelect), true);
            populateSubcategorySelect(profitFilterSubcategorySelect, loadedIncomeCategories, valueOf(profitFilterCategorySelect), true);
            resetTablePages();
            renderFilteredTables();
            setStatus(t("filtersCleared", "Filters cleared."), "success");
        });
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
            throw new Error(apiErrorMessage(response, body, path));
        }

        return body;
    }

    function renderFilteredTables() {
        renderTransactionRows(transactionsTableBody, loadedExpenses, loadedProfits);
        renderRows(expensesTableBody, applyRecordFilters(loadedExpenses, expenseFilterForm), "money-expense");
        renderRows(profitsTableBody, applyRecordFilters(loadedProfits, profitFilterForm), "money-income");
    }

    function applyRecordFilters(records, filterForm) {
        if (!filterForm) {
            return records;
        }

        const formData = new FormData(filterForm);
        const categoryId = String(formData.get("categoryFilter") || "").trim();
        const subcategoryId = String(formData.get("subcategoryFilter") || "").trim();
        const dateFrom = String(formData.get("dateFrom") || "").trim();
        const dateTo = String(formData.get("dateTo") || "").trim();
        const amountMin = numberOrNull(formData.get("amountMin"));
        const amountMax = numberOrNull(formData.get("amountMax"));
        const searchQuery = String(formData.get("searchQuery") || "").trim().toLowerCase();

        return records.filter(record => {
            const amount = Number(record.amount);
            return matchesCategoryFilter(record, categoryId, subcategoryId)
                && (!dateFrom || record.date > dateFrom)
                && (!dateTo || record.date < dateTo)
                && (amountMin === null || amount > amountMin)
                && (amountMax === null || amount < amountMax)
                && matchesSearchQuery(record, searchQuery);
        });
    }

    function matchesSearchQuery(record, query) {
        if (!query) {
            return true;
        }
        return searchableRecordText(record).includes(query);
    }

    function searchableRecordText(record) {
        return [
            record.date,
            record.category,
            record.categoryPath,
            record.description,
            record.amount,
            record.invoiceAttachmentFilename,
            reviewedInvoiceSearchText(record.invoiceReviewMetadata)
        ]
            .filter(value => value !== null && value !== undefined)
            .join(" ")
            .toLowerCase();
    }

    function reviewedInvoiceSearchText(metadata) {
        if (!metadata) {
            return "";
        }
        try {
            const parsed = JSON.parse(metadata);
            const reviewedItems = (((parsed || {}).reviewedInvoice || {}).reviewedLineItems || [])
                .flatMap(item => [
                    item.description,
                    item.unit,
                    item.category,
                    item.source,
                    item.finalAmount,
                    item.values && item.values.description,
                    item.values && item.values.category,
                    item.values && item.values.finalPrice
                ]);
            return [
                parsed.documentReviewState,
                parsed.lineItemsReviewState,
                parsed.reviewedInvoice && parsed.reviewedInvoice.merchant,
                parsed.reviewedInvoice && parsed.reviewedInvoice.category,
                parsed.uploadedDocument && parsed.uploadedDocument.name,
                ...reviewedItems
            ]
                .filter(value => value !== null && value !== undefined)
                .join(" ");
        } catch (error) {
            return metadata;
        }
    }

    function matchesCategoryFilter(record, categoryId, subcategoryId) {
        if (subcategoryId) {
            return String(record.categoryId || "") === subcategoryId;
        }
        if (!categoryId) {
            return true;
        }
        return String(record.categoryId || "") === categoryId
            || String(record.parentCategoryId || "") === categoryId;
    }

    function renderRows(tableBody, records, amountClass) {
        if (!tableBody) {
            return;
        }

        const visibleRecords = visibleTableRecords(tableBody, records);
        const hasActions = tableBody.dataset.actions === "true";
        const recordType = tableBody.dataset.recordType || "";
        const emptyColspan = hasActions ? 5 : 4;
        renderTableTotal(tableBody, records, amountClass);
        renderPagination(tableBody, records.length);

        if (!visibleRecords.length) {
            tableBody.innerHTML = `<tr><td colspan="${emptyColspan}">${escapeHtml(t("noRecords", "No records."))}</td></tr>`;
            return;
        }

        tableBody.innerHTML = visibleRecords.map(record => `
            <tr data-record-id="${escapeHtml(record.id)}" data-record-type="${escapeHtml(recordType)}">
                <td>${escapeHtml(record.date)}</td>
                <td>${escapeHtml(categoryLabel(record))}</td>
                <td>${renderDescriptionCell(record)}</td>
                <td class="${amountClass}">${formatMoney(record.amount)}</td>
                ${hasActions ? renderRecordActions(record, recordType) : ""}
            </tr>
        `).join("");
    }

    function renderDescriptionCell(record) {
        const attachmentLink = record.hasInvoiceAttachment
            ? `<button class="record-attachment-link" type="button" data-invoice-attachment="${escapeHtml(record.id)}">${escapeHtml(record.invoiceAttachmentFilename || "Invoice")}</button>`
            : "";
        return `
            <div class="record-description-cell">
                <span>${escapeHtml(record.description || "")}</span>
                ${attachmentLink}
            </div>
        `;
    }

    function renderRecordActions(record, recordType) {
        return `
            <td class="actions-column">
                <div class="table-action-row">
                    <button class="secondary-action" type="button" data-record-edit
                            data-record-id="${escapeHtml(record.id)}"
                            data-record-type="${escapeHtml(recordType)}">${escapeHtml(t("recordEdit", "Edit"))}</button>
                    <button class="danger-action" type="button" data-record-delete
                            data-record-id="${escapeHtml(record.id)}"
                            data-record-type="${escapeHtml(recordType)}">${escapeHtml(t("recordDelete", "Delete"))}</button>
                </div>
            </td>
        `;
    }

    function renderTransactionRows(tableBody, expenses, profits) {
        if (!tableBody) {
            return;
        }

        const transactions = [
            ...expenses.map(record => ({...record, type: "EXPENSE"})),
            ...profits.map(record => ({...record, type: "INCOME"}))
        ].sort((first, second) => {
            const dateComparison = second.date.localeCompare(first.date);
            if (dateComparison !== 0) {
                return dateComparison;
            }
            return Number(second.id || 0) - Number(first.id || 0);
        });

        const visibleRecords = visibleTableRecords(tableBody, transactions);
        if (!visibleRecords.length) {
            tableBody.innerHTML = `<tr><td colspan="5">${escapeHtml(t("noRecords", "No records."))}</td></tr>`;
            return;
        }

        tableBody.innerHTML = visibleRecords.map(record => {
            const amountClass = record.type === "INCOME" ? "money-income" : "money-expense";
            const typeLabel = record.type === "INCOME"
                ? t("chartIncome", "Income")
                : t("chartExpense", "Expense");
            return `
                <tr>
                    <td>${escapeHtml(record.date)}</td>
                    <td>${escapeHtml(typeLabel)}</td>
                    <td>${escapeHtml(categoryLabel(record))}</td>
                    <td>${escapeHtml(record.description || "")}</td>
                    <td class="${amountClass}">${formatMoney(record.amount)}</td>
                </tr>
            `;
        }).join("");
    }

    function numberOrNull(value) {
        if (value === null || value === "") {
            return null;
        }
        const number = Number(value);
        return Number.isFinite(number) ? number : null;
    }

    function visibleTableRecords(tableBody, records) {
        const rowLimit = Number(tableBody.dataset.rowLimit);
        if (!Number.isInteger(rowLimit) || rowLimit <= 0) {
            return paginatedRecords(tableBody, records);
        }
        return records.slice(0, rowLimit);
    }

    function paginatedRecords(tableBody, records) {
        const pageSizeSelect = document.querySelector(`[data-page-size-for="${tableBody.id}"]`);
        if (!pageSizeSelect) {
            return records;
        }

        const pageSize = Number(pageSizeSelect.value);
        if (!Number.isInteger(pageSize) || pageSize <= 0) {
            return records;
        }

        const totalPages = Math.max(1, Math.ceil(records.length / pageSize));
        const currentPage = Math.min(getCurrentPage(tableBody.id), totalPages);
        setCurrentPage(tableBody.id, currentPage);
        const startIndex = (currentPage - 1) * pageSize;
        return records.slice(startIndex, startIndex + pageSize);
    }

    function renderTableTotal(tableBody, records, amountClass) {
        const totalCell = document.getElementById(tableBody.id.replace("Body", "Total"));
        if (!totalCell) {
            return;
        }

        totalCell.textContent = formatMoney(sumAmounts(records));
        totalCell.classList.toggle("money-income", amountClass === "money-income");
        totalCell.classList.toggle("money-expense", amountClass === "money-expense");
    }

    function renderPagination(tableBody, totalRecords) {
        const pageSizeSelect = document.querySelector(`[data-page-size-for="${tableBody.id}"]`);
        const pageInfo = document.querySelector(`[data-page-info-for="${tableBody.id}"]`);
        const previousButton = document.querySelector(`[data-page-prev-for="${tableBody.id}"]`);
        const nextButton = document.querySelector(`[data-page-next-for="${tableBody.id}"]`);
        if (!pageSizeSelect || !pageInfo || !previousButton || !nextButton) {
            return;
        }

        const pageSize = Number(pageSizeSelect.value);
        const totalPages = Math.max(1, Math.ceil(totalRecords / pageSize));
        const currentPage = Math.min(getCurrentPage(tableBody.id), totalPages);
        const startRow = totalRecords === 0 ? 0 : (currentPage - 1) * pageSize + 1;
        const endRow = Math.min(currentPage * pageSize, totalRecords);

        pageInfo.textContent = t("tablePageInfo", "Showing {start}-{end} of {total}")
            .replace("{start}", startRow)
            .replace("{end}", endRow)
            .replace("{total}", totalRecords);
        previousButton.disabled = currentPage <= 1;
        nextButton.disabled = currentPage >= totalPages || totalRecords === 0;
    }

    function changePage(tableBodyId, direction) {
        const tableBody = document.getElementById(tableBodyId);
        const pageSizeSelect = document.querySelector(`[data-page-size-for="${tableBodyId}"]`);
        if (!tableBody || !pageSizeSelect) {
            return;
        }

        const filteredRecords = tableBodyId === "expensesTableBody"
            ? applyRecordFilters(loadedExpenses, expenseFilterForm)
            : applyRecordFilters(loadedProfits, profitFilterForm);
        const pageSize = Number(pageSizeSelect.value);
        const totalPages = Math.max(1, Math.ceil(filteredRecords.length / pageSize));
        const nextPage = Math.min(Math.max(getCurrentPage(tableBodyId) + direction, 1), totalPages);
        setCurrentPage(tableBodyId, nextPage);
        renderFilteredTables();
    }

    function getCurrentPage(tableBodyId) {
        return tablePageState[tableBodyId] || 1;
    }

    function setCurrentPage(tableBodyId, page) {
        tablePageState[tableBodyId] = page;
    }

    function resetTablePages() {
        Object.keys(tablePageState).forEach(tableBodyId => {
            tablePageState[tableBodyId] = 1;
        });
    }

    function populateMainCategorySelect(select, categoriesSource, placeholder) {
        if (!select) {
            return;
        }

        const selectedValue = select.value;
        const categories = categoriesSource
            .filter(category => !category.parentCategoryId)
            .sort(compareCategories);

        select.innerHTML = `<option value="">${escapeHtml(placeholder || t("categorySelectPlaceholder", "Select a category"))}</option>`;
        categories.forEach(category => {
            const option = document.createElement("option");
            option.value = category.id;
            option.textContent = category.name;
            option.dataset.name = category.name;
            select.appendChild(option);
        });

        if (categories.some(category => String(category.id) === selectedValue)) {
            select.value = selectedValue;
        }
    }

    function populateSubcategorySelect(select, categoriesSource, parentCategoryId, includeAllSubcategories) {
        if (!select) {
            return;
        }

        const selectedValue = select.value;
        const parentId = String(parentCategoryId || "");
        const subcategories = categoriesSource
            .filter(category => category.parentCategoryId)
            .filter(category => includeAllSubcategories
                ? (!parentId || String(category.parentCategoryId) === parentId)
                : (parentId && String(category.parentCategoryId) === parentId)
            )
            .sort(compareCategories);
        const placeholder = includeAllSubcategories
            ? t("categoryAllSubcategoriesPlaceholder", "All subcategories")
            : t("categorySelectSubcategoryPlaceholder", "Select a subcategory");

        select.innerHTML = `<option value="">${escapeHtml(placeholder)}</option>`;
        subcategories.forEach(category => {
            const option = document.createElement("option");
            option.value = category.id;
            option.textContent = category.name;
            option.dataset.name = category.name;
            select.appendChild(option);
        });

        select.disabled = !subcategories.length;
        if (subcategories.some(category => String(category.id) === selectedValue)) {
            select.value = selectedValue;
        }
    }

    function selectedCategory(container) {
        const subcategory = selectedOption(container.querySelector("[name='subcategorySelect']"));
        if (subcategory.id !== null) {
            return subcategory;
        }
        return selectedOption(container.querySelector("[name='categorySelect']"));
    }

    function selectedOption(select) {
        if (!select || !select.value) {
            return {id: null, name: ""};
        }
        const option = select.options[select.selectedIndex];
        return {
            id: Number(select.value),
            name: option.dataset.name || option.textContent.trim()
        };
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

    function valueOf(element) {
        return element ? element.value : "";
    }

    function descriptionValue(value) {
        const description = String(value || "").trim();
        return description || null;
    }

    function categoryLabel(record) {
        return record.categoryPath || record.category || "";
    }

    function findLoadedRecord(type, recordId) {
        return recordsForType(type).find(record => String(record.id) === String(recordId));
    }

    function recordsForType(type) {
        return type === "INCOME" ? loadedProfits : loadedExpenses;
    }

    function categoriesForType(type) {
        return type === "INCOME" ? loadedIncomeCategories : loadedExpenseCategories;
    }

    function recordPath(type, recordId) {
        return type === "INCOME" ? `/api/profits/${recordId}` : `/api/expenses/${recordId}`;
    }

    function formatAmountInput(value) {
        const number = Number(value);
        if (!Number.isFinite(number)) {
            return "";
        }
        return number.toFixed(2);
    }

    function renderTotals(expenses, profits) {
        if (!totalExpenses || !totalProfits || !netSavings) {
            return;
        }

        const expenseTotal = sumAmounts(expenses);
        const profitTotal = sumAmounts(profits);
        totalExpenses.textContent = formatMoney(expenseTotal);
        totalProfits.textContent = formatMoney(profitTotal);
        const balance = profitTotal - expenseTotal;
        netSavings.textContent = formatMoney(balance);
        netSavings.classList.toggle("money-income", balance >= 0);
        netSavings.classList.toggle("money-expense", balance < 0);
    }

    function sumAmounts(records) {
        return records.reduce((total, record) => total + Number(record.amount), 0);
    }

    function setStatus(message, type) {
        if (!statusText) {
            return;
        }

        statusText.textContent = message;
        statusText.classList.toggle("is-error", type === "error");
        statusText.classList.toggle("is-success", type === "success");
    }

    function formatMoney(value) {
        return new Intl.NumberFormat(i18n.locale || "en", {
            style: "currency",
            currency: "EUR"
        }).format(Number(value));
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function apiErrorMessage(response, body, path) {
        if (response.status === 404) {
            if (path.startsWith("/api/expenses/")) {
                return t("expenseNotFound", "Expense not found");
            }
            if (path.startsWith("/api/profits/")) {
                return t("profitNotFound", "Income not found");
            }
            return body && body.message ? body.message : t("requestFailed", "Request failed");
        }
        return body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`;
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

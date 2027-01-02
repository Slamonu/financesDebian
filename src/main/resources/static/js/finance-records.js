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
    const expenseInvoiceSelect = document.getElementById("expenseInvoiceSelect");
    const expenseInvoiceHint = document.getElementById("expenseInvoiceHint");
    const expenseCategoryFields = document.getElementById("expenseCategoryFields");
    const expenseAmountInput = document.getElementById("expenseAmount");
    const expenseDateInput = document.getElementById("expenseDate");
    const expenseDescriptionInput = document.getElementById("expenseDescription");
    // Person pickers and filters of a shared account (#94); hidden while the account has one member.
    const expensePersonSelect = document.getElementById("expensePersonSelect");
    const profitPersonSelect = document.getElementById("profitPersonSelect");
    const expenseFilterPersonSelect = document.getElementById("expenseFilterPersonSelect");
    const profitFilterPersonSelect = document.getElementById("profitFilterPersonSelect");
    const dashboardPersonFilter = document.getElementById("dashboardPersonFilter");
    // Who earned and spent what in a shared account (#119); hidden while the account has one member.
    const personBreakdown = document.getElementById("personBreakdown");
    const personBreakdownTableBody = document.getElementById("personBreakdownTableBody");
    const personBreakdownTableFoot = document.getElementById("personBreakdownTableFoot");
    const pageParameters = new URLSearchParams(window.location.search);
    // ?fromInvoice=<id> preselects a purchase invoice; ?expense=<id> opens that expense's invoice lines.
    let pendingInvoiceId = pageParameters.get("fromInvoice");
    let pendingExpenseId = pageParameters.get("expense");
    // Filter fields in the address (e.g. ?dateFrom=2026-08-31&dateTo=2026-10-01 from a dashboard bar, #92) fill
    // the search filters once, after the categories are loaded.
    let pendingAddressFilters = true;
    let availableInvoices = [];
    let expandedInvoiceExpenseId = null;
    const tablePageState = {};
    let loadedFromOfflineCache = false;
    let loadedExpenses = [];
    let loadedProfits = [];
    let loadedExpenseCategories = [];
    let loadedIncomeCategories = [];
    let loadedMembers = [];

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
        if (expenseInvoiceSelect) {
            expenseInvoiceSelect.addEventListener("change", applySelectedInvoice);
        }
        if (expenseFilterForm) {
            listenToFilterChanges(expenseFilterForm);
        }
        if (expenseCategorySelect) {
            expenseCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(expenseSubcategorySelect, loadedExpenseCategories, expenseCategorySelect.value, false);
            });
        }
        if (expenseFilterCategorySelect) {
            expenseFilterCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(expenseFilterSubcategorySelect, loadedExpenseCategories, expenseFilterCategorySelect.value, true);
            });
        }
        if (profitForm) {
            profitForm.addEventListener("submit", createProfit);
        }
        if (profitFilterForm) {
            listenToFilterChanges(profitFilterForm);
        }
        if (profitCategorySelect) {
            profitCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(profitSubcategorySelect, loadedIncomeCategories, profitCategorySelect.value, false);
            });
        }
        if (profitFilterCategorySelect) {
            profitFilterCategorySelect.addEventListener("change", () => {
                populateSubcategorySelect(profitFilterSubcategorySelect, loadedIncomeCategories, profitFilterCategorySelect.value, true);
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
        if (dashboardPersonFilter) {
            // The dashboard Person filter narrows the totals and the transactions table here, and the charts in
            // finance-charts.js, which listens to the same select.
            dashboardPersonFilter.addEventListener("change", () => {
                renderFilteredTables();
                renderTotals(loadedExpenses, loadedProfits);
            });
        }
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
            const [expenses, profits, categories, invoices, members] = await Promise.all([
                needsExpenses ? apiFetch("/api/expenses") : Promise.resolve([]),
                needsProfits ? apiFetch("/api/profits") : Promise.resolve([]),
                needsCategories ? apiFetch("/api/categories") : Promise.resolve([]),
                // Purchase invoices only feed the "From purchase invoice" picker; a failure there must not hide the records.
                expenseInvoiceSelect ? apiFetch("/api/invoice-products").catch(() => null) : Promise.resolve([]),
                window.financePeople ? window.financePeople.members() : Promise.resolve([])
            ]);
            loadedExpenses = expenses;
            loadedProfits = profits;
            loadedExpenseCategories = categories.filter(category => category.type === "EXPENSE");
            loadedIncomeCategories = categories.filter(category => category.type === "INCOME");
            loadedMembers = members || [];
            populatePersonSelects();
            populateMainCategorySelect(expenseCategorySelect, loadedExpenseCategories);
            populateSubcategorySelect(expenseSubcategorySelect, loadedExpenseCategories, valueOf(expenseCategorySelect), false);
            populateMainCategorySelect(expenseFilterCategorySelect, loadedExpenseCategories, t("categoryAllPlaceholder", "All categories"));
            populateSubcategorySelect(expenseFilterSubcategorySelect, loadedExpenseCategories, valueOf(expenseFilterCategorySelect), true);
            populateMainCategorySelect(profitCategorySelect, loadedIncomeCategories);
            populateSubcategorySelect(profitSubcategorySelect, loadedIncomeCategories, valueOf(profitCategorySelect), false);
            populateMainCategorySelect(profitFilterCategorySelect, loadedIncomeCategories, t("categoryAllPlaceholder", "All categories"));
            populateSubcategorySelect(profitFilterSubcategorySelect, loadedIncomeCategories, valueOf(profitFilterCategorySelect), true);
            applyAddressFilters();
            populateInvoiceSelect(invoices);
            showPendingExpense();
            renderFilteredTables();
            renderTotals(loadedExpenses, loadedProfits);
            if (window.financeCharts) {
                window.financeCharts.load();
            }
            setStatus(
                loadedFromOfflineCache
                    ? t("offlineCachedRecords", "Offline. Showing cached records.")
                    : t("recordsLoaded", "Records loaded."),
                "success"
            );
            if (expenseInvoiceSelect && invoices === null) {
                setStatus(t("expenseInvoicesLoadFailed", "Could not load purchase invoices."), "error");
            }
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    async function createExpense(event) {
        event.preventDefault();

        const formData = new FormData(expenseForm);
        const category = selectedCategory(expenseForm);
        const invoice = selectedInvoice();
        const requestBody = {
            amount: Number(formData.get("amount")),
            date: formData.get("date"),
            category: category.name,
            description: descriptionValue(formData.get("description")),
            categoryId: category.id
        };
        addPersonId(requestBody, expensePersonSelect);
        requestBody.clientRequestId = clientRequestIdFor(expenseForm);
        if (invoice) {
            // The server sets the amount to the invoice total and keeps the invoice lines on the expense.
            // No category: the invoice items carry their products' categories (#88).
            requestBody.invoiceProductDocumentId = invoice.id;
            requestBody.amount = Number(invoice.total);
            delete requestBody.category;
            delete requestBody.categoryId;
        }

        if (!invoice && !category.name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        const unlockSubmit = lockSubmit(expenseForm);
        if (!unlockSubmit) {
            return;
        }
        try {
            const created = await postExpense(requestBody);
            expenseForm.reset();
            delete expenseForm.dataset.clientRequestId;
            populatePersonSelects();
            if (expenseDescriptionInput) {
                delete expenseDescriptionInput.dataset.invoiceAutofill;
            }
            applySelectedInvoice();
            await loadAll();
            revealRecord(expensesTableBody, expenseFilterForm, loadedExpenses, created && created.id);
            setStatus(t("expenseCreated", "Expense created."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        } finally {
            unlockSubmit();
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
        addPersonId(requestBody, profitPersonSelect);
        requestBody.clientRequestId = clientRequestIdFor(profitForm);

        if (!category.name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        const unlockSubmit = lockSubmit(profitForm);
        if (!unlockSubmit) {
            return;
        }
        try {
            const created = await apiFetch("/api/profits", {
                method: "POST",
                body: JSON.stringify(requestBody)
            });
            profitForm.reset();
            delete profitForm.dataset.clientRequestId;
            populatePersonSelects();
            await loadAll();
            revealRecord(profitsTableBody, profitFilterForm, loadedProfits, created && created.id);
            setStatus(t("profitCreated", "Income created."), "success");
        } catch (error) {
            setStatus(error.message, "error");
        } finally {
            unlockSubmit();
        }
    }

    /**
     * The client request id of the record this form is creating (#101): made on the first try and kept until the
     * record is saved, so trying again after a failure (or a lost answer) can't save it twice.
     */
    function clientRequestIdFor(form) {
        if (!form.dataset.clientRequestId) {
            form.dataset.clientRequestId = newUuid();
        }
        return form.dataset.clientRequestId;
    }

    /** A random (version 4) UUID; crypto.randomUUID only exists on HTTPS and localhost, so it isn't relied on. */
    function newUuid() {
        if (window.crypto && typeof window.crypto.randomUUID === "function") {
            return window.crypto.randomUUID();
        }
        const bytes = window.crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 0x0f) | 0x40;
        bytes[8] = (bytes[8] & 0x3f) | 0x80;
        const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, "0")).join("");
        return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
    }

    /**
     * POST /api/expenses. When the server answers that a similar expense (same person, date and amount) is already
     * recorded, asks whether to save it anyway and, if so, sends it again with allowDuplicate (#100).
     */
    async function postExpense(requestBody) {
        const send = body => apiFetch("/api/expenses", {method: "POST", body: JSON.stringify(body)});
        try {
            return await send(requestBody);
        } catch (error) {
            if (error.code !== "POSSIBLE_DUPLICATE_EXPENSE") {
                throw error;
            }
            if (!window.confirm(t("expenseDuplicateConfirm",
                    "An expense with this amount and date is already recorded for this person. Save it anyway?"))) {
                throw new Error(t("expenseDuplicateNotSaved", "Not saved: a similar expense is already recorded."));
            }
            return send({...requestBody, allowDuplicate: true});
        }
    }

    /**
     * Disables the form's submit button while its record is being saved, so a double-click, or a second press on a
     * slow network, can't send it twice (#99). Returns the function that enables it again, or null when a save of
     * this form is already running (the caller then does nothing).
     */
    function lockSubmit(form) {
        if (form.dataset.saving === "true") {
            return null;
        }
        form.dataset.saving = "true";
        const buttons = Array.from(form.querySelectorAll('[type="submit"]'));
        buttons.forEach(button => {
            button.disabled = true;
        });
        return () => {
            delete form.dataset.saving;
            buttons.forEach(button => {
                button.disabled = false;
            });
        };
    }

    function handleRecordAction(event) {
        const invoiceToggle = event.target.closest("[data-invoice-toggle]");
        if (invoiceToggle) {
            toggleInvoiceDetail(invoiceToggle.dataset.invoiceToggle);
            return;
        }

        const attachmentButton = event.target.closest("[data-invoice-attachment]");
        if (attachmentButton) {
            openInvoiceAttachment(attachmentButton);
            return;
        }

        const invoiceFileButton = event.target.closest("[data-invoice-file]");
        if (invoiceFileButton) {
            openInvoiceFile(invoiceFileButton);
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
            <td class="record-category-cell">
                ${record.invoice
                    ? `<span class="record-category-from-items" title="${escapeHtml(t("expenseCategoryFromItems", "Categories come from the invoice items."))}">${escapeHtml(categoryLabel(record))}</span>`
                    : `<div class="inline-edit-stack">
                    <select name="categorySelect" data-edit-category-select></select>
                    <select name="subcategorySelect" data-edit-subcategory-select></select>
                </div>`}
            </td>
            <td>
                <input class="inline-input" type="text" name="description" maxlength="255"
                       value="${escapeHtml(record.description || "")}" data-edit-description>
            </td>
            <td>
                <input class="inline-input ${amountClass}" type="number" name="amount" min="0.01" step="0.01"
                       value="${escapeHtml(formatAmountInput(record.amount))}" data-edit-amount required
                       ${record.invoice ? `readonly title="${escapeHtml(t("expenseAmountFromInvoice", "The amount comes from the purchase invoice."))}"` : ""}>
            </td>
            <td class="record-person-cell">
                ${loadedMembers.length > 1
                    ? `<select name="personId" data-edit-person aria-label="${escapeHtml(t("personLabel", "Person"))}"></select>`
                    : escapeHtml(record.personName || "")}
            </td>
            <td>
                <div class="table-action-row">
                    <button class="secondary-action" type="button" data-record-save>${escapeHtml(t("recordSave", "Save"))}</button>
                    <button class="secondary-action" type="button" data-record-cancel>${escapeHtml(t("recordCancel", "Cancel"))}</button>
                    <button class="danger-action" type="button" data-record-delete>${escapeHtml(t("recordDelete", "Delete"))}</button>
                </div>
            </td>
        `;

        const personSelect = row.querySelector("[data-edit-person]");
        if (personSelect && window.financePeople) {
            window.financePeople.fill(personSelect, loadedMembers, {fallbackId: record.personId});
            personSelect.value = String(record.personId || "");
        }

        const categorySelect = row.querySelector("[data-edit-category-select]");
        const subcategorySelect = row.querySelector("[data-edit-subcategory-select]");
        if (!categorySelect) {
            return;
        }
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

        // An expense from a purchase invoice has no category to edit: its items carry them (#88).
        const hasCategory = Boolean(row.querySelector("[data-edit-category-select]"));
        const category = hasCategory ? selectedCategory(row) : null;
        if (hasCategory && !category.name) {
            setStatus(t("categoryRequired", "Choose or create a category."), "error");
            return;
        }

        const type = row.dataset.recordType;
        const requestBody = {
            amount: Number(row.querySelector("[data-edit-amount]").value),
            date: row.querySelector("[data-edit-date]").value,
            description: descriptionValue(row.querySelector("[data-edit-description]").value)
        };
        if (category) {
            requestBody.category = category.name;
            requestBody.categoryId = category.id;
        }
        addPersonId(requestBody, row.querySelector("[data-edit-person]"));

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
        await openStoredFile(`/api/expenses/${encodeURIComponent(expenseId)}/invoice-attachment`);
    }

    /** The scanned image or PDF of the purchase invoice an expense was created from (#104). */
    async function openInvoiceFile(button) {
        const documentId = button.dataset.invoiceFile;
        if (!documentId) {
            return;
        }
        await openStoredFile(`/api/invoice-products/${encodeURIComponent(documentId)}/file`);
    }

    /** Fetches a stored file with the login token and shows it in a new tab; it never has a public URL. */
    async function openStoredFile(path) {
        try {
            const response = await fetch(path, {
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

    /**
     * The search filters apply as soon as one changes (#91): typing, picking a date or a category. Filtering runs
     * in the browser over the loaded records, so doing it on every keystroke is cheap. Enter must not submit the form.
     */
    function listenToFilterChanges(filterForm) {
        filterForm.addEventListener("input", applyFilters);
        filterForm.addEventListener("change", applyFilters);
        filterForm.addEventListener("submit", event => {
            event.preventDefault();
            applyFilters();
        });
        filterForm.addEventListener("reset", resetFilters);
    }

    function applyAddressFilters() {
        if (!pendingAddressFilters) {
            return;
        }
        pendingAddressFilters = false;
        [
            [expenseFilterForm, expenseFilterSubcategorySelect, loadedExpenseCategories, expenseFilterCategorySelect],
            [profitFilterForm, profitFilterSubcategorySelect, loadedIncomeCategories, profitFilterCategorySelect]
        ].forEach(([filterForm, subcategorySelect, categories, categorySelect]) => {
            if (!filterForm) {
                return;
            }
            pageParameters.forEach((value, name) => {
                const field = filterForm.elements.namedItem(name);
                if (field && "value" in field) {
                    field.value = value;
                }
            });
            populateSubcategorySelect(subcategorySelect, categories, valueOf(categorySelect), true);
        });
    }

    function applyFilters() {
        resetTablePages();
        renderFilteredTables();
    }

    /**
     * A record you add shows up in its table (#98): filters that would hide it are cleared, the table goes to the
     * page that holds it, and the row is highlighted.
     */
    function revealRecord(tableBody, filterForm, records, recordId) {
        if (!tableBody || recordId === null || recordId === undefined) {
            return;
        }
        const id = String(recordId);
        const indexIn = list => list.findIndex(record => record && String(record.id) === id);
        if (indexIn(records) < 0) {
            return;
        }
        if (filterForm && indexIn(applyRecordFilters(records, filterForm)) < 0) {
            clearFilterFields(filterForm);
        }
        const index = indexIn(applyRecordFilters(records, filterForm));
        const pageSizeSelect = document.querySelector(`[data-page-size-for="${tableBody.id}"]`);
        const pageSize = pageSizeSelect ? Number(pageSizeSelect.value) : 0;
        setCurrentPage(tableBody.id, Number.isInteger(pageSize) && pageSize > 0 ? Math.floor(index / pageSize) + 1 : 1);
        renderFilteredTables();
        if (window.highlightNewRow) {
            window.highlightNewRow(tableBody.querySelector(`tr[data-record-id="${CSS.escape(id)}"]`));
        }
    }

    /** Empties a filter form without its reset event, which would replace the "created" message. */
    function clearFilterFields(filterForm) {
        filterForm.querySelectorAll("input, select").forEach(field => {
            if (field.type === "checkbox" || field.type === "radio") {
                field.checked = false;
            } else {
                field.value = "";
            }
        });
        populateSubcategorySelect(expenseFilterSubcategorySelect, loadedExpenseCategories, valueOf(expenseFilterCategorySelect), true);
        populateSubcategorySelect(profitFilterSubcategorySelect, loadedIncomeCategories, valueOf(profitFilterCategorySelect), true);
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
            const error = new Error(apiErrorMessage(response, body, path));
            error.status = response.status;
            error.code = body && body.code ? body.code : null;
            throw error;
        }

        return body;
    }

    function renderFilteredTables() {
        renderTransactionRows(transactionsTableBody, forDashboardPerson(loadedExpenses), forDashboardPerson(loadedProfits));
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
        const personId = String(formData.get("personFilter") || "").trim();

        return records
            .map(record => recordForCategoryFilter(record, categoryId, subcategoryId))
            .filter(record => {
            if (!record) {
                return false;
            }
            const amount = Number(record.amount);
            return (!dateFrom || record.date > dateFrom)
                && (!dateTo || record.date < dateTo)
                && (amountMin === null || amount > amountMin)
                && (amountMax === null || amount < amountMax)
                && (!personId || String(record.personId) === personId)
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
            reviewedInvoiceSearchText(record.invoiceReviewMetadata),
            purchaseInvoiceSearchText(record.invoice)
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

    /**
     * The record as the category filter shows it, or null when it doesn't match. An expense created from a
     * purchase invoice has no category of its own and matches through its items: it then shows only the
     * matching items, and their subtotal as its amount (#88).
     */
    function recordForCategoryFilter(record, categoryId, subcategoryId) {
        if (!record.invoice) {
            return matchesCategoryFilter(record, categoryId, subcategoryId) ? record : null;
        }
        if (!categoryId && !subcategoryId) {
            return record;
        }
        const lines = invoiceLines(record.invoice);
        const matching = lines.filter(line => matchesCategoryFilter(line, categoryId, subcategoryId));
        if (!matching.length) {
            return null;
        }
        if (matching.length === lines.length) {
            return record;
        }
        const subtotal = sumLineTotals(matching);
        return {
            ...record,
            amount: subtotal,
            invoice: {...record.invoice, lines: matching, total: subtotal, allLineCount: lines.length}
        };
    }

    function invoiceLines(invoice) {
        return Array.isArray(invoice && invoice.lines) ? invoice.lines : [];
    }

    function sumLineTotals(lines) {
        const cents = lines.reduce((sum, line) => sum + Math.round(Number(line.totalPrice || 0) * 100), 0);
        return cents / 100;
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
        const emptyColspan = hasActions ? 6 : 5;
        renderTableTotal(tableBody, records, amountClass);
        renderPagination(tableBody, records.length);

        if (!visibleRecords.length) {
            tableBody.innerHTML = `<tr><td colspan="${emptyColspan}">${escapeHtml(t("noRecords", "No records."))}</td></tr>`;
            return;
        }

        tableBody.innerHTML = visibleRecords.map(record => `
            <tr data-record-id="${escapeHtml(record.id)}" data-record-type="${escapeHtml(recordType)}">
                <td>${escapeHtml(record.date)}</td>
                <td class="record-category-cell">${escapeHtml(categoryLabel(record))}</td>
                <td class="record-description-column">${renderDescriptionCell(record)}</td>
                <td class="${amountClass}">${formatMoney(record.amount)}</td>
                ${renderPersonCell(record)}
                ${hasActions ? renderRecordActions(record, recordType) : ""}
            </tr>
            ${renderInvoiceDetailRow(record, emptyColspan)}
        `).join("");

        if (expandedInvoiceExpenseId) {
            setInvoiceDetailExpanded(expandedInvoiceExpenseId, true);
        }
    }

    function renderDescriptionCell(record) {
        const attachmentLink = record.hasInvoiceAttachment
            ? `<button class="record-attachment-link" type="button" data-invoice-attachment="${escapeHtml(record.id)}">${escapeHtml(record.invoiceAttachmentFilename || "Invoice")}</button>`
            : "";
        const invoiceToggle = record.invoice
            ? `<button class="record-attachment-link record-invoice-toggle" type="button" aria-expanded="false"
                       aria-controls="expense-invoice-${escapeHtml(record.id)}"
                       data-invoice-toggle="${escapeHtml(record.id)}">${escapeHtml(invoiceBadgeText(record.invoice))}</button>`
            : "";
        return `
            <div class="record-description-cell">
                <span>${escapeHtml(record.description || "")}</span>
                ${invoiceToggle}
                ${attachmentLink}
            </div>
        `;
    }

    /** The lines of the purchase invoice an expense was created from, in a row that the badge expands. */
    function renderInvoiceDetailRow(record, colspan) {
        if (!record.invoice) {
            return "";
        }
        const invoice = record.invoice;
        const lines = invoiceLines(invoice);
        const totalLabel = invoice.allLineCount
            ? t("expenseInvoiceMatchingTotal", "Subtotal of matching items")
            : t("expenseInvoiceLineTotal", "Total");
        return `
            <tr class="expense-invoice-detail" id="expense-invoice-${escapeHtml(record.id)}"
                data-invoice-detail-for="${escapeHtml(record.id)}" hidden>
                <td colspan="${colspan}">
                    <div class="expense-invoice-header">
                        <p class="expense-invoice-summary">${escapeHtml([
                            invoice.vendorName || t("expenseInvoiceNoVendor", "No vendor"),
                            invoice.purchaseDate,
                            invoice.originalFilename
                        ].filter(Boolean).join(" · "))}</p>
                        ${invoice.documentId != null
                            ? `<button class="record-attachment-link" type="button"
                                       data-invoice-file="${escapeHtml(invoice.documentId)}">${escapeHtml(t("expenseInvoiceOpenFile", "Open invoice file"))}</button>`
                            : ""}
                    </div>
                    <table class="expense-invoice-lines">
                        <thead>
                        <tr>
                            <th>${escapeHtml(t("expenseInvoiceProduct", "Product"))}</th>
                            <th>${escapeHtml(t("expenseInvoiceCategory", "Category"))}</th>
                            <th>${escapeHtml(t("expenseInvoiceQuantity", "Quantity"))}</th>
                            <th>${escapeHtml(t("expenseInvoiceUnitPrice", "Unit price"))}</th>
                            <th>${escapeHtml(t("expenseInvoiceDiscount", "Discount"))}</th>
                            <th>${escapeHtml(t("expenseInvoiceLineTotal", "Total"))}</th>
                        </tr>
                        </thead>
                        <tbody>
                        ${lines.map(line => `
                            <tr>
                                <td>${escapeHtml(line.name || "")}</td>
                                <td>${escapeHtml(line.categoryPath || "-")}</td>
                                <td>${escapeHtml(formatQuantity(line.quantity))} ${escapeHtml(line.unit || "")}</td>
                                <td>${escapeHtml(formatUnitPrice(line.unitPrice))}</td>
                                <td>${line.discountAmount ? escapeHtml(formatMoney(line.discountAmount)) : "-"}</td>
                                <td>${escapeHtml(formatMoney(line.totalPrice))}</td>
                            </tr>
                        `).join("")}
                        </tbody>
                        <tfoot>
                        <tr>
                            <td colspan="5">${escapeHtml(totalLabel)}</td>
                            <td>${escapeHtml(formatMoney(invoice.total))}</td>
                        </tr>
                        </tfoot>
                    </table>
                </td>
            </tr>
        `;
    }

    function invoiceBadgeText(invoice) {
        const lineCount = invoiceLines(invoice).length;
        const vendor = invoice.vendorName || t("expenseInvoiceNoVendor", "No vendor");
        if (invoice.allLineCount) {
            return t("expenseInvoiceBadgeFiltered", "Invoice · {vendor} · {count} of {all} items")
                .replace("{vendor}", vendor)
                .replace("{count}", lineCount)
                .replace("{all}", invoice.allLineCount);
        }
        return t("expenseInvoiceBadge", "Invoice · {vendor} · {count} items")
            .replace("{vendor}", vendor)
            .replace("{count}", lineCount);
    }

    function toggleInvoiceDetail(expenseId) {
        const detailRow = document.querySelector(`[data-invoice-detail-for="${CSS.escape(String(expenseId))}"]`);
        const expand = Boolean(detailRow && detailRow.hidden);
        expandedInvoiceExpenseId = expand ? String(expenseId) : null;
        setInvoiceDetailExpanded(expenseId, expand);
    }

    function setInvoiceDetailExpanded(expenseId, expanded) {
        const id = CSS.escape(String(expenseId));
        const detailRow = document.querySelector(`[data-invoice-detail-for="${id}"]`);
        const toggle = document.querySelector(`[data-invoice-toggle="${id}"]`);
        if (!detailRow || !toggle) {
            return;
        }
        detailRow.hidden = !expanded;
        toggle.setAttribute("aria-expanded", String(expanded));
    }

    function purchaseInvoiceSearchText(invoice) {
        if (!invoice) {
            return "";
        }
        const lines = Array.isArray(invoice.lines) ? invoice.lines : [];
        return [invoice.vendorName, invoice.originalFilename, ...lines.flatMap(line => [line.name, line.categoryPath])]
            .filter(Boolean)
            .join(" ");
    }

    /** Fills the "From purchase invoice" picker with the invoices that don't have an expense yet. */
    function populateInvoiceSelect(invoices) {
        if (!expenseInvoiceSelect) {
            return;
        }
        availableInvoices = (Array.isArray(invoices) ? invoices : []).filter(invoice => !invoice.expenseId);
        const wanted = pendingInvoiceId || expenseInvoiceSelect.value;
        pendingInvoiceId = null;
        expenseInvoiceSelect.innerHTML = `<option value="">${escapeHtml(t("expenseFromInvoiceNone", "None (plain expense)"))}</option>`
            + availableInvoices.map(invoice => `
                <option value="${escapeHtml(invoice.id)}" ${hasUnlinkedItems(invoice) ? "disabled" : ""}>${escapeHtml(invoiceOptionLabel(invoice))}</option>
            `).join("");
        expenseInvoiceSelect.value = availableInvoices.some(invoice => String(invoice.id) === String(wanted) && !hasUnlinkedItems(invoice))
            ? String(wanted)
            : "";
        applySelectedInvoice();
    }

    function invoiceOptionLabel(invoice) {
        return [
            invoice.purchaseDate || "-",
            invoice.vendorName || t("expenseInvoiceNoVendor", "No vendor"),
            formatMoney(invoice.total),
            hasUnlinkedItems(invoice) ? t("expenseInvoiceNeedsProducts", "link every item to a product first") : null
        ].filter(Boolean).join(" · ");
    }

    /** An expense can only be created from an invoice whose every item is linked to a catalog product (#88). */
    function hasUnlinkedItems(invoice) {
        return (Array.isArray(invoice.products) ? invoice.products : []).some(line => line.productId == null);
    }

    function selectedInvoice() {
        if (!expenseInvoiceSelect || !expenseInvoiceSelect.value) {
            return null;
        }
        return availableInvoices.find(invoice => String(invoice.id) === expenseInvoiceSelect.value) || null;
    }

    /** Copies the chosen invoice's total, date and vendor into the form; the amount can't be edited then. */
    function applySelectedInvoice() {
        const invoice = selectedInvoice();
        if (expenseAmountInput) {
            expenseAmountInput.readOnly = Boolean(invoice);
        }
        if (expenseInvoiceHint) {
            expenseInvoiceHint.hidden = !invoice;
        }
        if (expenseCategoryFields) {
            // The invoice items carry the categories, so an expense from an invoice has none (#88).
            expenseCategoryFields.hidden = Boolean(invoice);
        }
        if (!invoice) {
            return;
        }
        if (expenseAmountInput) {
            expenseAmountInput.value = formatAmountInput(invoice.total);
        }
        if (expenseDateInput && invoice.purchaseDate) {
            expenseDateInput.value = invoice.purchaseDate;
        }
        if (expenseDescriptionInput) {
            // Only replace a description the user didn't type themselves.
            const current = expenseDescriptionInput.value.trim();
            if (!current || current === expenseDescriptionInput.dataset.invoiceAutofill) {
                expenseDescriptionInput.value = invoice.vendorName || "";
                expenseDescriptionInput.dataset.invoiceAutofill = expenseDescriptionInput.value;
            }
        }
    }

    /** For ?expense=<id>: show the page that holds that expense and open its invoice lines. */
    function showPendingExpense() {
        if (!pendingExpenseId || !expensesTableBody) {
            return;
        }
        const expenseId = pendingExpenseId;
        pendingExpenseId = null;
        const records = applyRecordFilters(loadedExpenses, expenseFilterForm);
        const index = records.findIndex(record => String(record.id) === String(expenseId));
        if (index < 0) {
            return;
        }
        const pageSizeSelect = document.querySelector(`[data-page-size-for="${expensesTableBody.id}"]`);
        const pageSize = pageSizeSelect ? Number(pageSizeSelect.value) : 0;
        if (Number.isInteger(pageSize) && pageSize > 0) {
            setCurrentPage(expensesTableBody.id, Math.floor(index / pageSize) + 1);
        }
        expandedInvoiceExpenseId = records[index].invoice ? String(expenseId) : null;
        window.requestAnimationFrame(() => {
            const row = expensesTableBody.querySelector(`[data-record-id="${CSS.escape(String(expenseId))}"]`);
            if (row) {
                row.scrollIntoView({block: "center"});
            }
        });
    }

    function formatQuantity(value) {
        const number = Number(value);
        if (!Number.isFinite(number)) {
            return "";
        }
        return new Intl.NumberFormat(i18n.locale || "en", {maximumFractionDigits: 4}).format(number);
    }

    function formatUnitPrice(value) {
        const number = Number(value);
        if (!Number.isFinite(number)) {
            return "-";
        }
        return new Intl.NumberFormat(i18n.locale || "en", {
            style: "currency",
            currency: "EUR",
            minimumFractionDigits: 2,
            maximumFractionDigits: 4
        }).format(number);
    }

    function renderRecordActions(record, recordType) {
        return `
            <td class="actions-column record-actions-cell">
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
            tableBody.innerHTML = `<tr><td colspan="6">${escapeHtml(t("noRecords", "No records."))}</td></tr>`;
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
                    <td class="record-category-cell">${escapeHtml(categoryLabel(record))}</td>
                    <td class="record-description-column">${escapeHtml(record.description || "")}</td>
                    <td class="${amountClass}">${formatMoney(record.amount)}</td>
                    ${renderPersonCell(record)}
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
            // A filter can list subcategories of every category, so it names the category too (#90).
            option.textContent = includeAllSubcategories ? categoryPathLabel(category) : category.name;
            option.dataset.name = category.name;
            select.appendChild(option);
        });

        select.disabled = !subcategories.length;
        if (subcategories.some(category => String(category.id) === selectedValue)) {
            select.value = selectedValue;
        }
    }

    function categoryPathLabel(category) {
        if (category.categoryPath) {
            return category.categoryPath;
        }
        return category.parentCategoryName ? `${category.parentCategoryName} / ${category.name}` : category.name;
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
        if (record.invoice) {
            // An expense from a purchase invoice has no category of its own: list its items' categories (#88),
            // the one with the largest subtotal first. The cell wraps, however many there are (#93).
            return invoiceCategoriesBySubtotal(record.invoice).join(", ");
        }
        return record.categoryPath || record.category || "";
    }

    /** Category paths of an invoice's lines, the one with the largest subtotal first (ties keep line order). */
    function invoiceCategoriesBySubtotal(invoice) {
        const subtotals = new Map();
        invoiceLines(invoice).forEach(line => {
            if (line.categoryPath) {
                const cents = Math.round(Number(line.totalPrice || 0) * 100);
                subtotals.set(line.categoryPath, (subtotals.get(line.categoryPath) || 0) + cents);
            }
        });
        return [...subtotals.entries()]
            .sort((first, second) => second[1] - first[1])
            .map(([categoryPath]) => categoryPath);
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

    function renderTotals(allExpenses, allProfits) {
        renderPersonBreakdown(allExpenses, allProfits);
        if (!totalExpenses || !totalProfits || !netSavings) {
            return;
        }

        const expenses = forDashboardPerson(allExpenses);
        const profits = forDashboardPerson(allProfits);
        const expenseTotal = sumAmounts(expenses);
        const profitTotal = sumAmounts(profits);
        totalExpenses.textContent = formatMoney(expenseTotal);
        totalProfits.textContent = formatMoney(profitTotal);
        const balance = profitTotal - expenseTotal;
        netSavings.textContent = formatMoney(balance);
        netSavings.classList.toggle("money-income", balance >= 0);
        netSavings.classList.toggle("money-expense", balance < 0);
    }

    /** Each member's income, share of the income, spending and balance, whatever the Person filter says (#119). */
    function renderPersonBreakdown(allExpenses, allProfits) {
        if (!personBreakdown || !personBreakdownTableBody || !personBreakdownTableFoot) {
            return;
        }
        personBreakdown.hidden = loadedMembers.length < 2;
        const totalEarned = sumAmounts(allProfits);
        personBreakdownTableBody.innerHTML = loadedMembers.map(member => {
            const ofMember = record => String(record.personId) === String(member.id);
            const name = member.you ? `${member.name} (${t("personYou", "you")})` : member.name;
            return personBreakdownRow(name, sumAmounts(allProfits.filter(ofMember)), sumAmounts(allExpenses.filter(ofMember)),
                totalEarned, `data-person-id="${escapeHtml(member.id)}"`);
        }).join("");
        personBreakdownTableFoot.innerHTML =
            personBreakdownRow(t("personTotal", "Total"), totalEarned, sumAmounts(allExpenses), totalEarned, "");
    }

    function personBreakdownRow(name, earned, spent, totalEarned, attributes) {
        const balance = earned - spent;
        return `
            <tr ${attributes}>
                <th scope="row">${escapeHtml(name)}</th>
                <td class="money-income">${escapeHtml(formatMoney(earned))}</td>
                <td>${escapeHtml(formatShare(earned, totalEarned))}</td>
                <td class="money-expense">${escapeHtml(formatMoney(spent))}</td>
                <td class="${balance >= 0 ? "money-income" : "money-expense"}">${escapeHtml(formatMoney(balance))}</td>
            </tr>
        `;
    }

    /** A part of the total as a percentage; a dash while there is no income to share. */
    function formatShare(part, total) {
        if (!(total > 0)) {
            return "–";
        }
        return new Intl.NumberFormat(i18n.locale || "en", {style: "percent", maximumFractionDigits: 1}).format(part / total);
    }

    /** The records of the person chosen in the dashboard Person filter, or all of them (#94). */
    function forDashboardPerson(records) {
        const personId = dashboardPersonFilter ? dashboardPersonFilter.value : "";
        if (!personId) {
            return records;
        }
        return records.filter(record => String(record.personId) === personId);
    }

    function populatePersonSelects() {
        if (!window.financePeople) {
            return;
        }
        const me = window.financePeople.me(loadedMembers);
        const myId = me ? me.id : null;
        [expensePersonSelect, profitPersonSelect].forEach(select => {
            if (select) {
                select.value = "";
                window.financePeople.fill(select, loadedMembers, {fallbackId: myId});
            }
        });
        [expenseFilterPersonSelect, profitFilterPersonSelect, dashboardPersonFilter].forEach(select => {
            window.financePeople.fill(select, loadedMembers, {everyone: true});
        });
    }

    /** Sends the chosen Person when the account has more than one; otherwise the server uses the signed-in user. */
    function addPersonId(requestBody, select) {
        if (select && select.value && loadedMembers.length > 1) {
            requestBody.personId = Number(select.value);
        }
    }

    /** The record's Person, and who added and last edited it, and when (#94). */
    function renderPersonCell(record) {
        const audit = [];
        // Records from before #94 have no creation time; their creator is their person, so there is nothing to add.
        if (record.createdByName && (record.createdAt || record.createdByName !== record.personName)) {
            audit.push(auditLine(t("recordAddedBy", "Added by {name}"), record.createdByName, record.createdAt));
        }
        if (record.updatedByName) {
            audit.push(auditLine(t("recordEditedBy", "Edited by {name}"), record.updatedByName, record.updatedAt));
        }
        return `
            <td class="record-person-cell">
                <span class="record-person">${escapeHtml(record.personName || "")}</span>
                ${audit.map(line => `<small class="record-audit">${escapeHtml(line)}</small>`).join("")}
            </td>
        `;
    }

    function auditLine(template, name, when) {
        const line = template.replace("{name}", name);
        return when ? `${line} · ${formatDateTime(when)}` : line;
    }

    function formatDateTime(value) {
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) {
            return "";
        }
        return new Intl.DateTimeFormat(i18n.locale || "en", {dateStyle: "short", timeStyle: "short"}).format(date);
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

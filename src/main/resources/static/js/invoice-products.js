(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const form = document.getElementById("invoiceProductsForm");
    const rowsForm = document.getElementById("invoiceProductRowsForm");
    const fileInput = document.getElementById("invoiceProductFile");
    const photoInput = document.getElementById("invoiceProductPhoto");
    const takePhotoButton = document.getElementById("takeInvoicePhoto");
    const preview = document.getElementById("invoiceProductPreview");
    const rows = document.getElementById("invoiceProductRows");
    const addRowButton = document.getElementById("addInvoiceProductRow");
    const extractDraftButton = document.getElementById("extractInvoiceImportDraft");
    const applyDraftButton = document.getElementById("applyInvoiceImportDraft");
    const draftPanel = document.getElementById("invoiceImportDraftPanel");
    const draftSummary = document.getElementById("invoiceImportDraftSummary");
    const draftFields = document.getElementById("invoiceImportDraftFields");
    const draftWarnings = document.getElementById("invoiceImportDraftWarnings");
    const draftRows = document.getElementById("invoiceImportDraftRows");
    const draftRaw = document.getElementById("invoiceImportDraftRaw");
    const vendorSelect = document.getElementById("invoiceProductVendor");
    const purchaseDateInput = document.getElementById("invoiceProductPurchaseDate");
    const atcudInput = document.getElementById("invoiceProductAtcud");
    // #110: the invoice total and the check of the lines against it.
    const invoiceTotalInput = document.getElementById("invoiceProductInvoiceTotal");
    const vatTotalInput = document.getElementById("invoiceProductVatTotal");
    const totalCheck = document.getElementById("invoiceTotalCheck");
    const totalCheckSummary = document.getElementById("invoiceTotalCheckSummary");
    const totalMismatch = document.getElementById("invoiceTotalMismatch");
    const acceptTotalMismatch = document.getElementById("invoiceTotalAcceptMismatch");
    const totalMismatchNote = document.getElementById("invoiceTotalMismatchNote");
    const quickVendorToggle = document.getElementById("toggleQuickVendor");
    const quickVendorForm = document.getElementById("quickVendorForm");
    const quickVendorButton = document.getElementById("createQuickVendor");
    const statusText = document.getElementById("invoiceProductsStatus");
    const tableBody = document.getElementById("invoiceProductsTableBody");
    const listSummary = document.getElementById("invoiceProductsListSummary");
    const pageSizeSelect = document.querySelector('[data-page-size-for="invoiceProductsTableBody"]');
    const pageInfo = document.querySelector('[data-page-info-for="invoiceProductsTableBody"]');
    const previousPageButton = document.querySelector('[data-page-prev-for="invoiceProductsTableBody"]');
    const nextPageButton = document.querySelector('[data-page-next-for="invoiceProductsTableBody"]');
    const viewDialog = document.getElementById("invoiceProductViewDialog");
    const viewOpenLink = document.getElementById("invoiceProductViewOpen");
    const detailTitle = document.getElementById("invoiceProductDetailTitle");
    const detailSummary = document.getElementById("invoiceProductDetailSummary");
    const savedPreview = document.getElementById("invoiceProductSavedPreview");
    const detailRows = document.getElementById("invoiceProductDetailRows");
    let previewUrl = null;
    let savedPreviewUrl = null;
    // Thumbnail requests by document id (#106): each resolves to an object URL, or null when the server has none.
    const thumbnailRequests = new Map();
    let thumbnailObserver = null;
    // Bumped on every View, so a slow file from an earlier View never replaces the current one.
    let viewRequest = 0;
    // All saved documents and the page shown (#107).
    let savedDocuments = [];
    let currentPage = 1;
    let availableUnits = [];
    let availableVendors = [];
    let currentDraft = null;

    if (!form || !rowsForm) {
        return;
    }

    fileInput.addEventListener("change", () => {
        currentDraft = null;
        hideDraftPanel();
        clearMissingFields();
        renderPreview(fileInput.files && fileInput.files[0]);
    });
    // A field marked as not read from the receipt is unmarked once it is filled in (#117).
    missingCandidates().forEach(field => {
        ["input", "change"].forEach(eventName => field.addEventListener(eventName, () => {
            if (field.value) {
                setMissing(field, false);
            }
        }));
    });
    if (takePhotoButton && photoInput) {
        takePhotoButton.addEventListener("click", () => photoInput.click());
        photoInput.addEventListener("change", useTakenPhoto);
    }
    addRowButton.addEventListener("click", () => addProductRow());
    if (extractDraftButton) {
        extractDraftButton.addEventListener("click", extractImportDraft);
    }
    if (applyDraftButton) {
        applyDraftButton.addEventListener("click", applyImportDraftProducts);
    }
    rowsForm.addEventListener("submit", saveInvoiceProducts);
    vendorSelect.addEventListener("change", applyProductLinks);
    rowsForm.addEventListener("input", updateTotalCheck);
    if (invoiceTotalInput) {
        invoiceTotalInput.addEventListener("input", updateTotalCheck);
    }
    // Rows are also added, removed and filled from the draft without an input event.
    new MutationObserver(updateTotalCheck).observe(rows, {childList: true});
    if (pageSizeSelect) {
        pageSizeSelect.addEventListener("change", () => {
            currentPage = 1;
            renderDocumentPage();
        });
    }
    if (previousPageButton) {
        previousPageButton.addEventListener("click", () => changeDocumentPage(-1));
    }
    if (nextPageButton) {
        nextPageButton.addEventListener("click", () => changeDocumentPage(1));
    }
    if (viewDialog) {
        viewDialog.querySelector("[data-close-view]").addEventListener("click", () => viewDialog.close());
        // A click on the backdrop lands on the dialog itself, outside its box.
        viewDialog.addEventListener("click", event => {
            if (event.target !== viewDialog) {
                return;
            }
            const box = viewDialog.getBoundingClientRect();
            const inside = event.clientX >= box.left && event.clientX <= box.right
                    && event.clientY >= box.top && event.clientY <= box.bottom;
            if (!inside) {
                viewDialog.close();
            }
        });
        viewDialog.addEventListener("close", clearViewDialog);
    }
    if (quickVendorToggle) {
        quickVendorToggle.addEventListener("click", () => setQuickVendorVisible(quickVendorForm.hidden));
    }
    if (quickVendorButton) {
        quickVendorButton.addEventListener("click", createQuickVendor);
    }
    initialize();

    async function initialize() {
        setProductEditingEnabled(false);
        try {
            await loadUnits();
            await loadVendors();
            await loadCatalogProducts();
            addProductRow();
            setProductEditingEnabled(true);
        } catch (error) {
            setStatus(error.message || t("invoiceProductsUnitsLoadFailed", "Could not load units."), "error");
            return;
        }
        await loadDocuments();
        await takeHandedOverReceipt();
    }

    /*
     * Fix and save on the AI Invoice Reader (#117) opens this page with ?from=reader after keeping the receipt in this
     * browser: it is read into the draft here, with its lines filled in, ready to correct and save.
     */
    async function takeHandedOverReceipt() {
        const params = new URLSearchParams(window.location.search);
        if (params.get("from") !== "reader") {
            return;
        }
        let file = null;
        try {
            file = window.invoiceHandover ? await window.invoiceHandover.take() : null;
        } catch (error) {
            file = null;
        }
        // Only once the receipt is taken (and deleted), so reloading doesn't look for it again.
        params.delete("from");
        const query = params.toString();
        window.history.replaceState(window.history.state, "", `${window.location.pathname}${query ? `?${query}` : ""}${window.location.hash}`);
        if (!file) {
            setStatus(t("invoiceProductsHandoverMissing", "The receipt couldn't be brought over from the Invoice Reader: choose it again."), "error");
            return;
        }
        const files = new DataTransfer();
        files.items.add(file);
        fileInput.files = files.files;
        fileInput.dispatchEvent(new Event("change", {bubbles: true}));
        const extracted = await extractImportDraft();
        const lineItems = currentDraft && Array.isArray(currentDraft.lineItems) ? currentDraft.lineItems : [];
        if (extracted && lineItems.length) {
            applyImportDraftProducts();
            const duplicate = duplicateText(currentDraft);
            if (duplicate) {
                setStatus(duplicate, "error");
            }
        }
    }

    function renderPreview(file) {
        if (previewUrl) {
            URL.revokeObjectURL(previewUrl);
            previewUrl = null;
        }
        preview.replaceChildren();
        if (!file) {
            preview.hidden = true;
            return;
        }
        previewUrl = URL.createObjectURL(file);
        preview.appendChild(previewHeader(file.name || t("invoiceProductsPreview", "Preview"), previewUrl));
        if (file.type === "application/pdf") {
            const frame = document.createElement("iframe");
            frame.className = "invoice-pdf-preview-frame";
            frame.title = file.name || t("invoiceProductsPdf", "PDF document");
            frame.src = previewUrl;
            preview.appendChild(frame);
        } else {
            const image = document.createElement("img");
            image.alt = "";
            image.src = previewUrl;
            preview.appendChild(image);
        }
        preview.hidden = false;
    }

    function addProductRow(product) {
        if (!availableUnits.length) {
            setStatus(t("invoiceProductsUnitsRequired", "Create at least one unit in Categories before saving invoice products."), "error");
            return;
        }
        const row = document.createElement("article");
        row.className = "invoice-product-row";
        if (product && product.sourceName) {
            row.dataset.sourceName = product.sourceName;
        }
        row.innerHTML = `
            <div class="invoice-product-row-header">
                <h3>${escapeHtml(t("invoiceProductsProduct", "Product"))}</h3>
                <button class="danger-action compact-action" type="button" data-remove-row>${escapeHtml(t("invoiceProductsRemove", "Remove"))}</button>
            </div>
            <div class="invoice-product-grid">
                <div>
                    <label>${escapeHtml(t("invoiceProductsProductName", "Product name"))}</label>
                    <input data-product-field="name" type="text" maxlength="255" required list="catalogProductOptions" autocomplete="off" value="${escapeHtml(product && product.name || "")}">
                </div>
                <div>
                    <label>${escapeHtml(t("invoiceProductsQuantity", "Quantity"))}</label>
                    <input data-product-field="quantity" type="number" min="0.0001" step="0.0001" required value="${escapeHtml(product && product.quantity || "")}">
                </div>
                <div>
                    <label>${escapeHtml(t("invoiceProductsUnit", "Unit"))}</label>
                    <select data-product-field="unit" required>
                        ${unitOptionsHtml(product && product.unit)}
                    </select>
                </div>
                <div>
                    <label>${escapeHtml(t("invoiceProductsUnitPrice", "Unit price"))}</label>
                    <input data-product-field="unitPrice" type="number" min="0.0001" step="0.0001" required value="${escapeHtml(product && product.unitPrice || "")}">
                </div>
                <div>
                    <label>${escapeHtml(t("invoiceProductsDiscount", "Discount"))}</label>
                    <input data-product-field="discountAmount" type="number" min="0" step="0.01" placeholder="0.00" value="${escapeHtml(product && product.discountAmount || "")}">
                </div>
                <div>
                    <label>${escapeHtml(t("invoiceProductsTotalPrice", "Total price"))}</label>
                    <input class="derived-input" data-product-field="totalPrice" type="number" min="0.01" step="0.01" readonly value="${escapeHtml(product && product.totalPrice || "")}">
                </div>
                <div>
                    <label>${escapeHtml(t("invoiceProductsNotes", "Notes"))}</label>
                    <input data-product-field="notes" type="text" maxlength="255" value="${escapeHtml(product && product.notes || "")}">
                </div>
            </div>
        `;
        row.querySelector("[data-remove-row]").addEventListener("click", () => {
            row.remove();
            if (!rows.querySelector(".invoice-product-row")) {
                addProductRow();
            }
        });
        row.querySelector('[data-product-field="quantity"]').addEventListener("input", () => updateRowTotal(row));
        row.querySelector('[data-product-field="unitPrice"]').addEventListener("input", () => updateRowTotal(row));
        row.querySelector('[data-product-field="discountAmount"]').addEventListener("input", () => updateRowTotal(row));
        rows.appendChild(row);
        updateRowTotal(row);
    }

    async function extractImportDraft() {
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }
        const file = fileInput.files && fileInput.files[0];
        if (!file) {
            setStatus(t("invoiceProductsChooseFile", "Choose a PDF or image to upload."), "error");
            return;
        }
        const formData = new FormData();
        formData.append("file", file);
        setStatus(t("invoiceImportDraftExtracting", "Extracting invoice draft..."), "success");
        setSaving(true);

        try {
            const response = await fetch("/api/invoices/import-draft", {
                method: "POST",
                headers: {"Authorization": `Bearer ${token}`},
                body: formData
            });
            const body = await readResponseBody(response);
            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                return;
            }
            if (!response.ok) {
                throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
            }
            currentDraft = body;
            renderImportDraft(body);
            prefillDocumentFromDraft(body);
            markMissingFields();
            // The same file or ATCUD was already saved: say so before the lines are filled in (#17).
            const duplicate = duplicateText(body);
            if (duplicate) {
                setStatus(duplicate, "error");
            } else {
                setStatus(t("invoiceImportDraftReady", "Invoice draft extracted. Review values before saving."), "success");
            }
            return true;
        } catch (error) {
            currentDraft = null;
            hideDraftPanel();
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
            return false;
        } finally {
            setSaving(false);
        }
    }

    function renderImportDraft(draft) {
        if (!draftPanel || !draftFields || !draftWarnings || !draftRows || !draftRaw) {
            return;
        }
        const lineItems = Array.isArray(draft.lineItems) ? draft.lineItems : [];
        draftSummary.textContent = [
            draft.reviewRequired ? t("invoiceImportDraftNeedsReview", "Needs review") : t("invoiceImportDraftLooksGood", "Looks good"),
            lineItems.length ? `${lineItems.length} ${t("invoiceImportDraftLineItems", "line item(s)")}` : t("invoiceImportDraftNoLineItems", "no line items"),
            draft.overallConfidence ? `${Math.round(Number(draft.overallConfidence) * 100)}% ${t("invoiceImportDraftConfidence", "confidence")}` : ""
        ].filter(Boolean).join(" | ");

        draftFields.innerHTML = `
            <dl class="invoice-import-field-list">
                ${draftField("Merchant", draft.merchant)}
                ${draftField("Merchant NIF", draft.merchantNif)}
                ${draftField("Invoice number", draft.invoiceNumber)}
                ${draftField("ATCUD", draft.atcud)}
                ${draftField("Invoice date", draft.invoiceDate || draft.transactionDate)}
                ${draftField("Subtotal", moneyValue(draft.subtotal, draft.currency))}
                ${draftField("VAT", moneyValue(draft.taxTotal, draft.currency))}
                ${draftField("Total", moneyValue(draft.total, draft.currency))}
                ${draftField("Paid", moneyValue(draft.amountPaid, draft.currency))}
            </dl>
        `;

        const warnings = [
            duplicateText(draft),
            ...(Array.isArray(draft.reviewReasons) ? draft.reviewReasons : []),
            ...(Array.isArray(draft.validationMessages) ? draft.validationMessages : []),
            ...(Array.isArray(draft.warnings) ? draft.warnings : [])
        ].filter(Boolean);
        draftWarnings.innerHTML = warnings.length
                ? `<ul class="invoice-import-warning-list">${warnings.map(warning => `<li>${escapeHtml(warning)}</li>`).join("")}</ul>`
                : `<p class="status-text is-success">${escapeHtml(t("invoiceImportDraftNoWarnings", "No extraction warnings reported."))}</p>`;

        draftRows.replaceChildren();
        if (!lineItems.length) {
            const row = document.createElement("tr");
            row.innerHTML = `<td colspan="6">${escapeHtml(t("invoiceImportDraftNoProducts", "No product rows were extracted."))}</td>`;
            draftRows.appendChild(row);
        } else {
            lineItems.forEach(item => {
                const row = document.createElement("tr");
                row.innerHTML = `
                    <td>
                        <strong>${escapeHtml(item.productName || "-")}</strong>
                        ${item.productCode ? `<small>${escapeHtml(item.productCode)}</small>` : ""}
                    </td>
                    <td>${escapeHtml(item.quantity == null ? "-" : item.quantity)}</td>
                    <td>${escapeHtml(item.unitPrice == null ? "-" : item.unitPrice)}</td>
                    <td>${escapeHtml(item.discountAmount == null ? "-" : item.discountAmount)}</td>
                    <td>${escapeHtml(item.finalAmount == null ? "-" : item.finalAmount)}</td>
                    <td>${escapeHtml(itemReviewText(item))}</td>
                `;
                draftRows.appendChild(row);
            });
        }
        draftRaw.textContent = draft.rawOcrText || "";
        draftPanel.hidden = false;
    }

    function applyImportDraftProducts() {
        const lineItems = currentDraft && Array.isArray(currentDraft.lineItems) ? currentDraft.lineItems : [];
        if (!lineItems.length) {
            setStatus(t("invoiceImportDraftNoProducts", "No product rows were extracted."), "error");
            return;
        }
        rows.replaceChildren();
        lineItems.forEach(item => addProductRow(productFromDraftItem(item)));
        applyProductLinks();
        setStatus(t("invoiceImportDraftApplied", "Extracted products copied into editable rows. Review before saving."), "success");
    }

    function productFromDraftItem(item) {
        const quantity = numberOrNull(item.quantity);
        const unitPrice = numberOrNull(item.unitPrice);
        const finalAmount = numberOrNull(item.finalAmount);
        const discountAmount = numberOrNull(item.discountAmount);
        const grossAmount = finalAmount != null ? finalAmount + (discountAmount || 0) : null;
        const notes = [
            item.needsReview ? "OCR review needed" : "OCR draft",
            item.confidence ? `confidence ${Math.round(Number(item.confidence) * 100)}%` : "",
            item.productCode ? `code ${item.productCode}` : ""
        ].filter(Boolean).join(" | ");
        return {
            name: item.productName || "",
            // The text read stays with the line, so saving teaches which product it is at this vendor (#111).
            sourceName: item.productName || null,
            quantity: quantity,
            unit: matchingUnit(item.unit),
            unitPrice: unitPrice != null ? unitPrice : (quantity && grossAmount != null ? Math.round((grossAmount / quantity + Number.EPSILON) * 10000) / 10000 : null),
            discountAmount: discountAmount != null && discountAmount > 0 ? discountAmount : null,
            totalPrice: null,
            notes: notes.slice(0, 255)
        };
    }

    function hideDraftPanel() {
        if (draftPanel) {
            draftPanel.hidden = true;
        }
        if (draftFields) {
            draftFields.replaceChildren();
        }
        if (draftWarnings) {
            draftWarnings.replaceChildren();
        }
        if (draftRows) {
            draftRows.replaceChildren();
        }
        if (draftRaw) {
            draftRaw.textContent = "";
        }
    }

    async function saveInvoiceProducts(event) {
        event.preventDefault();
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }
        const file = fileInput.files && fileInput.files[0];
        if (!availableUnits.length) {
            setStatus(t("invoiceProductsUnitsRequired", "Create at least one unit in Categories before saving invoice products."), "error");
            return;
        }
        if (!file) {
            setStatus(t("invoiceProductsChooseFile", "Choose a PDF or image to upload."), "error");
            return;
        }
        const products = collectProducts();
        if (!products.length) {
            setStatus(t("invoiceProductsAddOne", "Add at least one product."), "error");
            return;
        }
        if (products.some(product => !product.unit)) {
            setStatus(t("invoiceProductsUnitRequired", "Select a unit for each product."), "error");
            return;
        }
        if (products.some(product => product.quantity == null || product.unitPrice == null)) {
            setStatus(t("invoiceProductsQuantityUnitPriceRequired", "Enter quantity and unit price for each product."), "error");
            return;
        }
        if (products.some(product => product.totalPrice == null || product.totalPrice < 0
                || (product.discountAmount != null && product.discountAmount < 0))) {
            setStatus(t("invoiceProductsDiscountInvalid", "Discount cannot be negative or greater than quantity multiplied by unit price."), "error");
            return;
        }

        if (!vendorSelect.value) {
            setStatus(t("invoiceProductsVendorRequired", "Select the vendor where the products were bought."), "error");
            return;
        }
        if (!purchaseDateInput.value) {
            setStatus(t("invoiceProductsPurchaseDateRequired", "Enter the purchase date printed on the invoice."), "error");
            return;
        }

        const check = totalCheckState();
        if (check && check.mismatch && !(acceptTotalMismatch && acceptTotalMismatch.checked)) {
            setStatus(t("invoiceTotalMismatchConfirm",
                    "The lines add up to {lines}, but the invoice total is {total}. Fix the lines, or confirm the difference and say why.")
                    .replace("{lines}", formatEuro(check.lines))
                    .replace("{total}", formatEuro(check.total)), "error");
            return;
        }
        const mismatchNote = totalMismatchNote ? totalMismatchNote.value.trim() : "";
        if (check && check.mismatch && !mismatchNote) {
            setStatus(t("invoiceTotalMismatchNoteRequired", "Say why the lines don't add up to the invoice total."), "error");
            return;
        }

        const formData = new FormData();
        formData.append("file", file);
        formData.append("products", JSON.stringify(products));
        formData.append("vendorId", vendorSelect.value);
        formData.append("purchaseDate", purchaseDateInput.value);
        const vatTotal = vatTotalInput ? vatTotalInput.value.trim() : "";
        if (vatTotal) {
            formData.append("vatTotal", vatTotal);
        }
        const atcud = atcudInput ? atcudInput.value.trim() : "";
        if (atcud) {
            formData.append("atcud", atcud);
        }
        if (check) {
            formData.append("invoiceTotal", check.total.toFixed(2));
            if (check.mismatch) {
                formData.append("acceptTotalMismatch", "true");
                formData.append("totalMismatchNote", mismatchNote);
            }
        }
        setStatus(t("invoiceProductsSaving", "Saving..."), "success");
        setSaving(true);

        try {
            const response = await fetch("/api/invoice-products", {
                method: "POST",
                headers: {"Authorization": `Bearer ${token}`},
                body: formData
            });
            const body = await readResponseBody(response);
            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                return;
            }
            if (!response.ok) {
                throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
            }
            rows.replaceChildren();
            addProductRow();
            form.reset();
            if (acceptTotalMismatch) {
                acceptTotalMismatch.checked = false;
            }
            if (totalMismatchNote) {
                totalMismatchNote.value = "";
            }
            updateTotalCheck();
            clearMissingFields();
            renderPreview(null);
            setStatus(t("invoiceProductsSaved", "Invoice products saved."), "success");
            await loadDocuments();
            // A purchase invoice you save shows up in the saved documents (#98), on the page that holds it (#107).
            if (body && body.id !== undefined && body.id !== null) {
                showDocumentPage(body.id);
            }
            if (body && body.id !== undefined && body.id !== null && window.highlightNewRow) {
                window.highlightNewRow(tableBody.querySelector(`tr[data-document-id="${CSS.escape(String(body.id))}"]`));
            }
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        } finally {
            setSaving(false);
        }
    }

    async function loadVendors(selectedId) {
        const token = tokenOrRedirect();
        if (!token) {
            throw new Error(t("authenticationRequired", "Authentication is required."));
        }
        const response = await fetch("/api/vendors", {
            headers: {"Authorization": `Bearer ${token}`}
        });
        const body = await readResponseBody(response);
        if (!response.ok) {
            throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
        }
        availableVendors = Array.isArray(body) ? body : [];
        const keep = selectedId != null ? String(selectedId) : vendorSelect.value;
        vendorSelect.innerHTML = `<option value="">${escapeHtml(t("invoiceProductsSelectVendor", "Select a vendor"))}</option>`
                + availableVendors.map(vendor => `<option value="${escapeHtml(vendor.id)}">${escapeHtml(vendorLabel(vendor))}</option>`).join("");
        if (availableVendors.some(vendor => String(vendor.id) === keep)) {
            vendorSelect.value = keep;
        }
    }

    async function loadCatalogProducts() {
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }
        try {
            const response = await fetch("/api/products", {headers: {"Authorization": `Bearer ${token}`}});
            const body = await readResponseBody(response);
            if (!response.ok) {
                return;
            }
            let list = document.getElementById("catalogProductOptions");
            if (!list) {
                list = document.createElement("datalist");
                list.id = "catalogProductOptions";
                rowsForm.appendChild(list);
            }
            list.innerHTML = (Array.isArray(body) ? body : [])
                    .map(product => `<option value="${escapeHtml(product.name)}"></option>`)
                    .join("");
        } catch (error) {
            // Suggestions are optional; saving still links lines by name on the server.
        }
    }

    function vendorLabel(vendor) {
        return vendor.location ? `${vendor.name} (${vendor.location})` : vendor.name;
    }

    function setQuickVendorVisible(visible) {
        quickVendorForm.hidden = !visible;
        quickVendorToggle.setAttribute("aria-expanded", String(visible));
        if (visible) {
            document.getElementById("quickVendorName").focus();
        }
    }

    async function createQuickVendor() {
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }
        const name = document.getElementById("quickVendorName").value.trim();
        if (!name) {
            setStatus(t("vendorNameRequired", "Enter a vendor name."), "error");
            return;
        }
        try {
            const response = await fetch("/api/vendors", {
                method: "POST",
                headers: {"Authorization": `Bearer ${token}`, "Content-Type": "application/json"},
                body: JSON.stringify({
                    name,
                    nif: document.getElementById("quickVendorNif").value.trim(),
                    location: document.getElementById("quickVendorLocation").value.trim()
                })
            });
            const body = await readResponseBody(response);
            if (!response.ok) {
                throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
            }
            await loadVendors(body.id);
            ["quickVendorName", "quickVendorNif", "quickVendorLocation"].forEach(id => {
                document.getElementById(id).value = "";
            });
            setQuickVendorVisible(false);
            setStatus(t("vendorCreated", "Vendor created."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    /**
     * "This file was already saved as a purchase invoice: Vendor, date." when the draft matches a saved purchase
     * invoice (same file or ATCUD, #17), otherwise null.
     */
    function duplicateText(draft) {
        const duplicate = draft && draft.duplicateOf;
        if (!duplicate) {
            return null;
        }
        const prefix = duplicate.reason === "SAME_ATCUD"
                ? t("invoiceImportDraftDuplicateAtcud", "A purchase invoice with this ATCUD was already saved:")
                : t("invoiceImportDraftDuplicateFile", "This file was already saved as a purchase invoice:");
        const details = [duplicate.vendorName, duplicate.purchaseDate].filter(Boolean).join(", ");
        return `${prefix} ${details || `#${duplicate.documentId}`}.`;
    }

    function prefillDocumentFromDraft(draft) {
        if (atcudInput && draft && draft.atcud && !atcudInput.value) {
            atcudInput.value = draft.atcud;
        }
        // The draft's total is the fiscal QR code's when it could be read (#109); the lines are checked against it (#110).
        const draftTotal = Number(draft && draft.total);
        if (invoiceTotalInput && draft && draft.total != null && Number.isFinite(draftTotal) && draftTotal > 0
                && !invoiceTotalInput.value) {
            invoiceTotalInput.value = draftTotal.toFixed(2);
            updateTotalCheck();
        }
        // The VAT total printed on the receipt, the fiscal QR code's when it was read (#117).
        const draftVat = Number(draft && draft.taxTotal);
        if (vatTotalInput && draft && draft.taxTotal != null && Number.isFinite(draftVat) && draftVat >= 0
                && !vatTotalInput.value) {
            vatTotalInput.value = draftVat.toFixed(2);
        }
        const draftDate = draft && (draft.invoiceDate || draft.transactionDate);
        if (draftDate && !purchaseDateInput.value && /^\d{4}-\d{2}-\d{2}/.test(String(draftDate))) {
            purchaseDateInput.value = String(draftDate).slice(0, 10);
        }
        const nif = String(draft && draft.merchantNif || "").replace(/\D/g, "");
        if (nif && !vendorSelect.value) {
            const match = availableVendors.find(vendor => vendor.nif === nif);
            if (match) {
                vendorSelect.value = String(match.id);
            } else {
                openQuickVendorFromDraft(nif, draft.merchant);
            }
        }
    }

    /* None of your vendors has the NIF read from the receipt: the new-vendor form opens with it and the name (#117). */
    function openQuickVendorFromDraft(nif, name) {
        if (!quickVendorForm) {
            return;
        }
        const nifInput = document.getElementById("quickVendorNif");
        const nameInput = document.getElementById("quickVendorName");
        if (nifInput && !nifInput.value) {
            nifInput.value = nif;
        }
        if (nameInput && !nameInput.value && name) {
            nameInput.value = String(name).trim();
        }
        // Opened without moving the focus: on a phone that would pop the keyboard up over the draft.
        quickVendorForm.hidden = false;
        quickVendorToggle.setAttribute("aria-expanded", "true");
    }

    /* The fields a receipt should give; the ones it didn't are marked until filled in (#117). */
    function missingCandidates() {
        return [vendorSelect, purchaseDateInput, invoiceTotalInput, vatTotalInput].filter(Boolean);
    }

    function markMissingFields() {
        missingCandidates().forEach(field => setMissing(field, !field.value));
    }

    function clearMissingFields() {
        missingCandidates().forEach(field => setMissing(field, false));
    }

    function setMissing(field, missing) {
        let hint = document.getElementById(`${field.id}Missing`);
        if (!missing && !hint) {
            return;
        }
        if (!hint) {
            hint = document.createElement("small");
            hint.id = `${field.id}Missing`;
            hint.className = "field-missing-hint";
            hint.textContent = t("invoiceProductsNotRead", "Not read from the receipt: fill it in.");
            const anchor = field === vendorSelect && field.closest(".vendor-select-row") ? field.closest(".vendor-select-row") : field;
            anchor.insertAdjacentElement("afterend", hint);
        }
        hint.hidden = !missing;
        field.classList.toggle("is-missing", missing);
        if (missing) {
            field.setAttribute("aria-describedby", hint.id);
        } else if (field.getAttribute("aria-describedby") === hint.id) {
            field.removeAttribute("aria-describedby");
        }
    }

    async function loadUnits() {
        const token = tokenOrRedirect();
        if (!token) {
            throw new Error(t("authenticationRequired", "Authentication is required."));
        }
        const response = await fetch("/api/units", {
            headers: {"Authorization": `Bearer ${token}`}
        });
        const body = await readResponseBody(response);
        if (response.status === 401 && window.financeAuth) {
            window.financeAuth.handleUnauthorized();
            throw new Error(t("authenticationRequired", "Authentication is required."));
        }
        if (!response.ok) {
            throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
        }
        availableUnits = (Array.isArray(body) ? body : [])
                .filter(unit => unit && String(unit.name || "").trim())
                .sort((first, second) => String(first.name || "").localeCompare(String(second.name || ""), i18n.locale || "en"));
        if (!availableUnits.length) {
            throw new Error(t("invoiceProductsUnitsRequired", "Create at least one unit in Categories before saving invoice products."));
        }
    }

    function collectProducts() {
        return Array.from(rows.querySelectorAll(".invoice-product-row"))
                .map(row => ({
                    row,
                    product: {
                        name: stringValue(row, "name"),
                        quantity: numberValue(row, "quantity"),
                        unit: stringValue(row, "unit"),
                        unitPrice: numberValue(row, "unitPrice"),
                        discountAmount: numberValue(row, "discountAmount"),
                        totalPrice: calculatedRowTotal(row),
                        notes: stringValue(row, "notes")
                    }
                }))
                .filter(({product}) => Object.values(product).some(value => value !== null && value !== ""))
                .map(({row, product}) => row.dataset.sourceName ? {...product, sourceName: row.dataset.sourceName} : product);
    }

    async function loadDocuments() {
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }
        try {
            const response = await fetch("/api/invoice-products", {
                headers: {"Authorization": `Bearer ${token}`}
            });
            const body = await readResponseBody(response);
            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                return;
            }
            if (!response.ok) {
                throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
            }
            renderDocuments(Array.isArray(body) ? body : []);
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function renderDocuments(documents) {
        savedDocuments = documents;
        renderDocumentPage();
    }

    function documentPageSize() {
        const size = pageSizeSelect ? Number(pageSizeSelect.value) : 0;
        return Number.isInteger(size) && size > 0 ? size : savedDocuments.length || 1;
    }

    function documentPageCount() {
        return Math.max(1, Math.ceil(savedDocuments.length / documentPageSize()));
    }

    function changeDocumentPage(direction) {
        currentPage = Math.min(Math.max(currentPage + direction, 1), documentPageCount());
        renderDocumentPage();
    }

    function showDocumentPage(documentId) {
        const index = savedDocuments.findIndex(doc => String(doc.id) === String(documentId));
        if (index >= 0) {
            currentPage = Math.floor(index / documentPageSize()) + 1;
            renderDocumentPage();
        }
    }

    function renderDocumentPagination() {
        const total = savedDocuments.length;
        const size = documentPageSize();
        const start = total === 0 ? 0 : (currentPage - 1) * size + 1;
        const end = Math.min(currentPage * size, total);
        if (pageInfo) {
            pageInfo.textContent = t("tablePageInfo", "Showing {start}-{end} of {total}")
                    .replace("{start}", start)
                    .replace("{end}", end)
                    .replace("{total}", total);
        }
        if (previousPageButton) {
            previousPageButton.disabled = currentPage <= 1;
        }
        if (nextPageButton) {
            nextPageButton.disabled = currentPage >= documentPageCount() || total === 0;
        }
    }

    /** The saved documents on the current page (#107), like the Expenses and Incomes tables. */
    function renderDocumentPage() {
        const documents = savedDocuments;
        // After a delete the page may be past the end: go back to the last one.
        currentPage = Math.min(Math.max(currentPage, 1), documentPageCount());
        renderDocumentPagination();
        if (thumbnailObserver) {
            thumbnailObserver.disconnect();
        }
        tableBody.replaceChildren();
        if (!documents.length) {
            const row = document.createElement("tr");
            row.innerHTML = `<td colspan="7">${escapeHtml(t("invoiceProductsNoDocuments", "No invoice product documents stored yet."))}</td>`;
            tableBody.appendChild(row);
            listSummary.textContent = t("invoiceProductsNoDocuments", "No invoice product documents stored yet.");
            closeViewDialog();
            return;
        }
        listSummary.textContent = t("invoiceProductsLoaded", "{count} document(s) stored.").replace("{count}", documents.length);
        const size = documentPageSize();
        documents.slice((currentPage - 1) * size, currentPage * size).forEach(doc => {
            const row = document.createElement("tr");
            row.dataset.documentId = String(doc.id);
            const products = Array.isArray(doc.products) ? doc.products : [];
            row.innerHTML = `
                <td>
                    <div class="invoice-document-cell">
                        <button class="invoice-document-thumb" type="button" data-document-thumb="${escapeHtml(doc.id)}"
                                aria-label="${escapeHtml(t("invoiceProductsViewNamed", "View {name}").replace("{name}", doc.originalFilename || ""))}"></button>
                        <span class="invoice-document-name">
                            <strong>${escapeHtml(doc.originalFilename || "-")}</strong>
                            <small>${escapeHtml(doc.contentType || "")}</small>
                        </span>
                    </div>
                </td>
                <td>${escapeHtml(doc.vendorName || "-")}</td>
                <td>${escapeHtml(doc.purchaseDate || "-")}</td>
                <td>${escapeHtml(formatDate(doc.uploadedAt))}</td>
                <td>${escapeHtml(formatBytes(doc.sizeBytes))}</td>
                <td class="invoice-product-list-cell">${itemsToggleHtml(doc, products)}</td>
                <td class="actions-column">
                    <div class="table-action-row">
                        <button class="secondary-action compact-action" type="button" data-view-document="${escapeHtml(doc.id)}">${escapeHtml(t("invoiceProductsView", "View"))}</button>
                        ${expenseActionHtml(doc)}
                        <button class="danger-action compact-action" type="button" data-delete-document="${escapeHtml(doc.id)}">${escapeHtml(t("invoiceProductsDelete", "Delete"))}</button>
                    </div>
                </td>
            `;
            row.querySelector("[data-view-document]").addEventListener("click", () => viewSavedDocument(doc));
            const thumbButton = row.querySelector("[data-document-thumb]");
            thumbButton.addEventListener("click", () => viewSavedDocument(doc));
            observeThumbnail(thumbButton);
            row.querySelector("[data-delete-document]").addEventListener("click", () => deleteDocument(doc.id));
            tableBody.appendChild(row);
            if (products.length) {
                const itemsRow = itemsDetailRow(doc, products);
                tableBody.appendChild(itemsRow);
                row.querySelector("[data-items-toggle]").addEventListener("click", event => {
                    const expanded = event.currentTarget.getAttribute("aria-expanded") === "true";
                    event.currentTarget.setAttribute("aria-expanded", String(!expanded));
                    itemsRow.hidden = expanded;
                });
            }
        });
    }

    /** Compact rows (#108): "8 items · €49.29", which expands the lines in a row under it. */
    function itemsToggleHtml(doc, products) {
        if (!products.length) {
            return "-";
        }
        const total = doc.total != null
                ? Number(doc.total)
                : products.reduce((sum, product) => sum + (Number(product.totalPrice) || 0), 0);
        const summary = (products.length === 1
                ? t("invoiceProductsItemsOne", "1 item · {total}")
                : t("invoiceProductsItemsMany", "{count} items · {total}").replace("{count}", products.length))
                .replace("{total}", formatEuro(total));
        return `<button class="record-attachment-link record-invoice-toggle" type="button" aria-expanded="false"
                        aria-controls="invoice-items-${escapeHtml(doc.id)}"
                        data-items-toggle="${escapeHtml(doc.id)}">${escapeHtml(summary)}</button>`;
    }

    function itemsDetailRow(doc, products) {
        const row = document.createElement("tr");
        row.className = "expense-invoice-detail invoice-items-detail";
        row.id = `invoice-items-${doc.id}`;
        row.dataset.itemsDetailFor = String(doc.id);
        row.hidden = true;
        row.innerHTML = `
            <td colspan="7">
                <table class="expense-invoice-lines invoice-items-lines">
                    <thead>
                    <tr>
                        <th>${escapeHtml(t("expenseInvoiceProduct", "Product"))}</th>
                        <th>${escapeHtml(t("expenseInvoiceQuantity", "Quantity"))}</th>
                        <th>${escapeHtml(t("expenseInvoiceUnitPrice", "Unit price"))}</th>
                        <th>${escapeHtml(t("expenseInvoiceDiscount", "Discount"))}</th>
                        <th>${escapeHtml(t("expenseInvoiceLineTotal", "Total"))}</th>
                        <th>${escapeHtml(t("invoiceProductsNotes", "Notes"))}</th>
                    </tr>
                    </thead>
                    <tbody>
                    ${products.map(product => `
                        <tr>
                            <td>${escapeHtml(product.name || "-")}${product.productId ? "" : ` <small class="muted-text">(${escapeHtml(t("invoiceProductsNotInCatalog", "not in catalog"))})</small>`}</td>
                            <td>${escapeHtml(product.quantity == null ? "-" : `${product.quantity}${product.unit ? " " + product.unit : ""}`)}</td>
                            <td>${escapeHtml(product.unitPrice == null ? "-" : formatEuro(product.unitPrice, 4))}</td>
                            <td>${escapeHtml(product.discountAmount ? "-" + formatEuro(product.discountAmount) : "-")}</td>
                            <td>${escapeHtml(product.totalPrice == null ? "-" : formatEuro(product.totalPrice))}</td>
                            <td>${escapeHtml(product.notes || "")}</td>
                        </tr>
                    `).join("")}
                    </tbody>
                </table>
            </td>
        `;
        return row;
    }

    /** Euros in the page's language; unit prices keep up to 4 decimals (fuel is priced per litre to 3). */
    function formatEuro(value, maximumFractionDigits = 2) {
        const number = Number(value);
        if (!Number.isFinite(number)) {
            return "-";
        }
        try {
            return new Intl.NumberFormat(i18n.locale || "en", {
                style: "currency",
                currency: "EUR",
                minimumFractionDigits: 2,
                maximumFractionDigits
            }).format(number);
        } catch (error) {
            return `€${number.toFixed(2)}`;
        }
    }

    /**
     * "Create expense" opens the Expenses page with this invoice chosen in "From purchase invoice";
     * once an expense exists, "View expense" opens it with the invoice lines expanded (issue #87).
     * While an item isn't linked to a catalog product there is nothing to create yet (issue #88).
     */
    function expenseActionHtml(doc) {
        if (doc.expenseId) {
            return `<a class="secondary-action compact-action" data-view-expense="${escapeHtml(doc.expenseId)}"
                       href="/expenses?expense=${encodeURIComponent(doc.expenseId)}">${escapeHtml(t("invoiceProductsViewExpense", "View expense"))}</a>`;
        }
        if ((Array.isArray(doc.products) ? doc.products : []).some(line => line.productId == null)) {
            return `<span class="field-hint" data-create-expense-blocked="${escapeHtml(doc.id)}">${escapeHtml(t("invoiceProductsCreateExpenseBlocked", "Link every item to a product to create its expense"))}</span>`;
        }
        return `<a class="secondary-action compact-action" data-create-expense="${escapeHtml(doc.id)}"
                   href="/expenses?fromInvoice=${encodeURIComponent(doc.id)}">${escapeHtml(t("invoiceProductsCreateExpense", "Create expense"))}</a>`;
    }

    /** View (#106): the saved invoice in a popup with its lines; the file is fetched with the login token. */
    async function viewSavedDocument(savedDocument) {
        const token = tokenOrRedirect();
        if (!token || !viewDialog) {
            return;
        }
        const request = ++viewRequest;
        clearViewDialog();
        renderDocumentDetails(savedDocument);
        savedPreview.textContent = t("invoiceProductsLoadingPreview", "Loading preview...");
        if (!viewDialog.open) {
            viewDialog.showModal();
        }

        try {
            const response = await fetch(`/api/invoice-products/${encodeURIComponent(savedDocument.id)}/file`, {
                headers: {"Authorization": `Bearer ${token}`}
            });
            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                return;
            }
            if (!response.ok) {
                throw new Error(`${t("requestFailed", "Request failed")} ${response.status}`);
            }
            const blob = await response.blob();
            if (request !== viewRequest || !viewDialog.open) {
                return;
            }
            renderSavedPreview(blob, savedDocument);
        } catch (error) {
            savedPreview.textContent = "";
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function renderSavedPreview(blob, savedDocument) {
        if (savedPreviewUrl) {
            URL.revokeObjectURL(savedPreviewUrl);
        }
        savedPreviewUrl = URL.createObjectURL(blob);
        savedPreview.replaceChildren();
        if (viewOpenLink) {
            viewOpenLink.href = savedPreviewUrl;
            viewOpenLink.hidden = false;
        }
        if (savedDocument.contentType === "application/pdf") {
            const frame = document.createElement("iframe");
            frame.className = "invoice-pdf-preview-frame";
            frame.title = savedDocument.originalFilename || t("invoiceProductsPdf", "PDF document");
            frame.src = savedPreviewUrl;
            savedPreview.appendChild(frame);
            return;
        }
        if (String(savedDocument.contentType || "").startsWith("image/")) {
            const image = document.createElement("img");
            image.alt = "";
            image.src = savedPreviewUrl;
            savedPreview.appendChild(image);
        }
    }

    function previewHeader(filename, url) {
        const header = document.createElement("div");
        header.className = "invoice-preview-bar";
        header.innerHTML = `
            <strong>${escapeHtml(filename || t("invoiceProductsPreview", "Preview"))}</strong>
            <a class="secondary-action compact-action" href="${escapeHtml(url)}" target="_blank" rel="noopener">${escapeHtml(t("invoiceProductsOpen", "Open"))}</a>
        `;
        return header;
    }

    function renderDocumentDetails(savedDocument) {
        const products = Array.isArray(savedDocument.products) ? savedDocument.products : [];
        detailTitle.textContent = savedDocument.originalFilename || t("invoiceProductsSelectedInvoice", "Selected invoice");
        detailSummary.textContent = [
            savedDocument.vendorName,
            savedDocument.purchaseDate,
            t("invoiceProductsDetailSummary", "{count} product(s) associated with this invoice.").replace("{count}", products.length)
        ].filter(Boolean).join(" · ");
        detailRows.replaceChildren();
        if (!products.length) {
            const row = document.createElement("tr");
            row.innerHTML = `<td colspan="7">${escapeHtml(t("invoiceProductsNoProducts", "No products stored for this invoice."))}</td>`;
            detailRows.appendChild(row);
            return;
        }
        products.forEach(product => {
            const row = document.createElement("tr");
            row.innerHTML = `
                <td>${escapeHtml(product.name || "-")}${product.productId ? "" : ` <small class="muted-text">(${escapeHtml(t("invoiceProductsNotInCatalog", "not in catalog"))})</small>`}</td>
                <td>${escapeHtml(product.quantity == null ? "-" : product.quantity)}</td>
                <td>${escapeHtml(product.unit || "-")}</td>
                <td>${escapeHtml(product.unitPrice == null ? "-" : product.unitPrice)}</td>
                <td>${escapeHtml(product.discountAmount == null ? "-" : product.discountAmount)}</td>
                <td>${escapeHtml(product.totalPrice == null ? "-" : product.totalPrice)}</td>
                <td>${escapeHtml(product.notes || "-")}</td>
            `;
            detailRows.appendChild(row);
        });
    }

    function closeViewDialog() {
        if (viewDialog && viewDialog.open) {
            viewDialog.close();
        }
        clearViewDialog();
    }

    function clearViewDialog() {
        if (savedPreviewUrl) {
            URL.revokeObjectURL(savedPreviewUrl);
            savedPreviewUrl = null;
        }
        if (viewOpenLink) {
            viewOpenLink.hidden = true;
            viewOpenLink.removeAttribute("href");
        }
        if (savedPreview) {
            savedPreview.replaceChildren();
        }
        if (detailRows) {
            detailRows.replaceChildren();
        }
    }

    /** Thumbnails (#106) load as their rows come near the screen, so a long list doesn't fetch them all. */
    function observeThumbnail(button) {
        if (!("IntersectionObserver" in window)) {
            loadThumbnail(button);
            return;
        }
        if (!thumbnailObserver) {
            thumbnailObserver = new IntersectionObserver(entries => {
                entries.forEach(entry => {
                    if (entry.isIntersecting) {
                        thumbnailObserver.unobserve(entry.target);
                        loadThumbnail(entry.target);
                    }
                });
            }, {rootMargin: "200px 0px"});
        }
        thumbnailObserver.observe(button);
    }

    async function loadThumbnail(button) {
        const documentId = button.dataset.documentThumb;
        if (!thumbnailRequests.has(documentId)) {
            thumbnailRequests.set(documentId, fetchThumbnail(documentId));
        }
        showThumbnail(button, await thumbnailRequests.get(documentId));
    }

    async function fetchThumbnail(documentId) {
        const token = window.financeAuth && window.financeAuth.getToken();
        if (!token) {
            thumbnailRequests.delete(documentId);
            return null;
        }
        try {
            const response = await fetch(`/api/invoice-products/${encodeURIComponent(documentId)}/thumbnail`, {
                headers: {"Authorization": `Bearer ${token}`}
            });
            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                return null;
            }
            // 204: the server can't make one (e.g. a WebP), so the row keeps a file icon.
            return response.status === 200 ? URL.createObjectURL(await response.blob()) : null;
        } catch (error) {
            // Offline or the server is unreachable: show the icon now and try again on the next load.
            thumbnailRequests.delete(documentId);
            return null;
        }
    }

    function showThumbnail(button, url) {
        if (!button.isConnected) {
            return;
        }
        button.replaceChildren();
        button.classList.toggle("is-missing", !url);
        if (url) {
            const image = document.createElement("img");
            image.alt = "";
            image.src = url;
            button.appendChild(image);
        }
    }

    function forgetThumbnail(documentId) {
        const key = String(documentId);
        const request = thumbnailRequests.get(key);
        thumbnailRequests.delete(key);
        if (request) {
            request.then(url => {
                if (url) {
                    URL.revokeObjectURL(url);
                }
            });
        }
    }

    async function deleteDocument(documentId) {
        if (!window.confirm(t("invoiceProductsDeleteConfirm", "Delete this invoice product document?"))) {
            return;
        }
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }
        try {
            const response = await fetch(`/api/invoice-products/${encodeURIComponent(documentId)}`, {
                method: "DELETE",
                headers: {"Authorization": `Bearer ${token}`}
            });
            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                return;
            }
            if (!response.ok) {
                const body = await readResponseBody(response);
                throw new Error(body && body.message ? body.message : `${t("requestFailed", "Request failed")} ${response.status}`);
            }
            forgetThumbnail(documentId);
            setStatus(t("invoiceProductsDeleted", "Invoice product document deleted."), "success");
            await loadDocuments();
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        }
    }

    function stringValue(row, field) {
        const input = row.querySelector(`[data-product-field="${field}"]`);
        return input ? input.value.trim() : "";
    }

    function numberValue(row, field) {
        const raw = stringValue(row, field);
        if (!raw) {
            return null;
        }
        const value = Number(raw.replace(",", "."));
        return Number.isFinite(value) ? value : null;
    }

    /**
     * Fills in the lines read from the invoice with the products they were linked to before at the chosen vendor
     * (#111), and marks them. A line whose name you already changed is left alone; a failed lookup changes nothing.
     */
    async function applyProductLinks() {
        const vendorId = vendorSelect.value;
        const candidates = Array.from(rows.querySelectorAll(".invoice-product-row"))
                .filter(row => row.dataset.sourceName && !row.dataset.linkApplied
                        && stringValue(row, "name") === row.dataset.sourceName.trim());
        const token = window.financeAuth && window.financeAuth.getToken();
        if (!vendorId || !candidates.length || !token) {
            return;
        }
        const query = new URLSearchParams();
        candidates.forEach(row => query.append("names", row.dataset.sourceName));
        try {
            const response = await fetch(`/api/vendors/${encodeURIComponent(vendorId)}/product-links?${query}`, {
                headers: {"Authorization": `Bearer ${token}`}
            });
            const body = response.ok ? await readResponseBody(response) : null;
            if (!Array.isArray(body) || vendorSelect.value !== vendorId) {
                return;
            }
            const productsBySource = new Map(body.map(link => [link.sourceName, link.productName]));
            candidates.forEach(row => {
                const productName = productsBySource.get(row.dataset.sourceName);
                const nameInput = row.querySelector('[data-product-field="name"]');
                if (!productName || !nameInput || nameInput.value.trim() !== row.dataset.sourceName.trim()) {
                    return;
                }
                nameInput.value = productName;
                row.dataset.linkApplied = "true";
                const hint = document.createElement("p");
                hint.className = "invoice-product-linked-hint";
                hint.dataset.linkedHint = "";
                hint.textContent = t("invoiceProductsLinkedBefore", "Linked before: {source}").replace("{source}", row.dataset.sourceName);
                row.querySelector(".invoice-product-row-header").after(hint);
            });
        } catch (error) {
            // Only a suggestion: without it the lines keep the text read.
        }
    }

    /**
     * The invoice total against the sum of the lines, in cents to avoid rounding noise (#110): null without a total,
     * otherwise {total, lines, difference, mismatch}. More than 1 cent apart is a mismatch, as on the server.
     */
    function totalCheckState() {
        const total = invoiceTotalInput ? Number.parseFloat(invoiceTotalInput.value) : Number.NaN;
        if (!Number.isFinite(total) || total <= 0) {
            return null;
        }
        const linesCents = Array.from(rows.querySelectorAll(".invoice-product-row"))
                .map(row => calculatedRowTotal(row))
                .filter(value => value != null)
                .reduce((sum, value) => sum + Math.round(value * 100), 0);
        const totalCents = Math.round(total * 100);
        const differenceCents = Math.abs(totalCents - linesCents);
        return {
            total: totalCents / 100,
            lines: linesCents / 100,
            difference: differenceCents / 100,
            mismatch: differenceCents > 1
        };
    }

    function updateTotalCheck() {
        if (!totalCheck || !totalCheckSummary || !totalMismatch) {
            return;
        }
        const check = totalCheckState();
        totalCheck.hidden = check == null;
        totalMismatch.hidden = !(check && check.mismatch);
        if (!check) {
            totalCheckSummary.textContent = "";
            return;
        }
        totalCheckSummary.textContent = t("invoiceTotalCheckSummary", "Lines: {lines} · Invoice total: {total} · Difference: {difference}")
                .replace("{lines}", formatEuro(check.lines))
                .replace("{total}", formatEuro(check.total))
                .replace("{difference}", formatEuro(check.difference));
        totalCheckSummary.classList.toggle("is-error", check.mismatch);
        totalCheckSummary.classList.toggle("is-success", !check.mismatch);
    }

    function updateRowTotal(row) {
        const totalInput = row.querySelector('[data-product-field="totalPrice"]');
        if (!totalInput) {
            return;
        }
        const total = calculatedRowTotal(row);
        totalInput.value = total == null ? "" : total.toFixed(2);
    }

    function calculatedRowTotal(row) {
        const quantity = numberValue(row, "quantity");
        const unitPrice = numberValue(row, "unitPrice");
        if (quantity == null || unitPrice == null) {
            return null;
        }
        const grossAmount = Math.round((quantity * unitPrice + Number.EPSILON) * 100) / 100;
        const discountAmount = numberValue(row, "discountAmount");
        if (discountAmount == null) {
            return grossAmount;
        }
        return Math.round((grossAmount - discountAmount + Number.EPSILON) * 100) / 100;
    }

    async function readResponseBody(response) {
        const contentType = response.headers.get("content-type") || "";
        return contentType.includes("application/json") ? response.json() : response.text();
    }

    function tokenOrRedirect() {
        const token = window.financeAuth && window.financeAuth.getToken();
        if (!token) {
            setStatus(t("authenticationRequired", "Authentication is required."), "error");
            if (window.financeAuth) {
                window.financeAuth.handleUnauthorized();
            }
            return null;
        }
        return token;
    }

    /* A photo from the phone's camera (#113) becomes the invoice's file, as if it had been chosen there. */
    function useTakenPhoto() {
        const photo = photoInput.files && photoInput.files[0];
        if (!photo) {
            return;
        }
        const files = new DataTransfer();
        files.items.add(photo);
        fileInput.files = files.files;
        photoInput.value = "";
        fileInput.dispatchEvent(new Event("change", {bubbles: true}));
    }

    function setSaving(saving) {
        rowsForm.querySelectorAll("button, input, select").forEach(element => {
            element.disabled = saving;
        });
        fileInput.disabled = saving;
        if (takePhotoButton) {
            takePhotoButton.disabled = saving;
        }
        if (extractDraftButton) {
            extractDraftButton.disabled = saving;
        }
    }

    function setProductEditingEnabled(enabled) {
        addRowButton.disabled = !enabled;
        rowsForm.querySelectorAll("button, input, select").forEach(element => {
            element.disabled = !enabled;
        });
    }

    function unitOptionsHtml(selectedUnit) {
        const selectedValue = normalizeUnitName(selectedUnit);
        return [
            `<option value=""${selectedValue ? "" : " selected"}>${escapeHtml(t("invoiceProductsSelectUnit", "Select unit"))}</option>`,
            ...availableUnits.map(unit => {
                const value = String(unit.name || "");
                const selected = normalizeUnitName(value) === selectedValue ? " selected" : "";
                return `<option value="${escapeHtml(value)}"${selected}>${escapeHtml(value)}</option>`;
            })
        ].join("");
    }

    function normalizeUnitName(value) {
        return String(value == null ? "" : value).trim().toLowerCase();
    }

    function draftField(label, value) {
        return `
            <div>
                <dt>${escapeHtml(label)}</dt>
                <dd>${escapeHtml(value == null || value === "" ? "-" : value)}</dd>
            </div>
        `;
    }

    function moneyValue(value, currency) {
        if (value == null || value === "") {
            return null;
        }
        return `${currency || "EUR"} ${value}`;
    }

    function itemReviewText(item) {
        const reasons = Array.isArray(item.reviewReasons) ? item.reviewReasons.filter(Boolean) : [];
        if (item.needsReview || reasons.length) {
            return reasons.length ? reasons.join("; ") : t("invoiceImportDraftNeedsReview", "Needs review");
        }
        return t("invoiceImportDraftLooksGood", "Looks good");
    }

    function numberOrNull(value) {
        if (value == null || value === "") {
            return null;
        }
        const number = Number(String(value).replace(",", "."));
        return Number.isFinite(number) ? number : null;
    }

    function matchingUnit(value) {
        const normalized = normalizeUnitName(value);
        if (!normalized) {
            return "";
        }
        const match = availableUnits.find(unit => normalizeUnitName(unit.name) === normalized);
        return match ? match.name : "";
    }

    function formatDate(value) {
        if (!value) {
            return "-";
        }
        const date = new Date(value);
        return Number.isNaN(date.getTime()) ? value : date.toLocaleString(i18n.locale || undefined);
    }

    function formatBytes(value) {
        if (!Number.isFinite(Number(value))) {
            return "-";
        }
        const bytes = Number(value);
        if (bytes < 1024) {
            return `${bytes} B`;
        }
        if (bytes < 1024 * 1024) {
            return `${(bytes / 1024).toFixed(1)} KB`;
        }
        return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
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

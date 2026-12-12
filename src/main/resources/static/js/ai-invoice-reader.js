(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const form = document.getElementById("aiInvoiceReaderForm");
    const fileInput = document.getElementById("aiInvoiceImage");
    const dropZone = document.getElementById("aiInvoiceDropZone");
    const preview = document.getElementById("aiInvoicePreview");
    const statusText = document.getElementById("aiInvoiceReaderStatus");
    const summary = document.getElementById("aiInvoiceReaderSummary");
    const ocrText = document.getElementById("aiInvoiceOcrText");
    const processingResult = document.getElementById("aiInvoiceProcessingResult");
    const analyzeButton = document.getElementById("aiInvoiceAnalyzeButton");
    const fixAndSaveButton = document.getElementById("aiInvoiceFixAndSave");
    const fixHint = document.getElementById("aiInvoiceFixHint");
    let previewUrl = null;

    if (!form || !fileInput) {
        return;
    }

    fileInput.addEventListener("change", () => {
        hideFixAndSave();
        renderPreview(selectedFile());
    });
    form.addEventListener("submit", analyzeInvoice);
    if (fixAndSaveButton) {
        fixAndSaveButton.addEventListener("click", fixAndSave);
    }

    if (dropZone) {
        ["dragenter", "dragover"].forEach(eventName => {
            dropZone.addEventListener(eventName, event => {
                event.preventDefault();
                dropZone.classList.add("is-dragging");
            });
        });
        ["dragleave", "drop"].forEach(eventName => {
            dropZone.addEventListener(eventName, event => {
                event.preventDefault();
                dropZone.classList.remove("is-dragging");
            });
        });
        dropZone.addEventListener("drop", event => {
            const files = event.dataTransfer && event.dataTransfer.files;
            if (!files || !files.length) {
                return;
            }
            fileInput.files = files;
            renderPreview(selectedFile());
        });
    }

    async function analyzeInvoice(event) {
        event.preventDefault();
        const token = tokenOrRedirect();
        if (!token) {
            return;
        }

        const file = selectedFile();
        if (!file) {
            setStatus(t("aiInvoiceReaderChooseFile", "Choose an invoice file to analyze."), "error");
            return;
        }
        if (!isSupportedFile(file)) {
            setStatus(t("aiInvoiceReaderUnsupported", "Only PDF and image invoice files are supported."), "error");
            return;
        }

        const formData = new FormData();
        formData.append("file", file);
        hideFixAndSave();
        setLoading(true);
        setStatus(t("aiInvoiceReaderAnalyzing", "Processing invoice locally..."), "success");
        if (summary) {
            summary.textContent = t("aiInvoiceReaderAnalyzing", "Processing invoice locally...");
        }
        if (ocrText) {
            ocrText.value = "";
        }
        if (processingResult) {
            processingResult.hidden = true;
            processingResult.replaceChildren();
        }

        try {
            const response = await fetch("/api/invoices/process", {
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
            renderProcessingResult(body || {});
            showFixAndSave(body || {});
            renderOcrText(body && body.draft && typeof body.draft.sourceText === "string" ? body.draft.sourceText : "");
            setStatus(t("aiInvoiceReaderAnalyzed", "Invoice processing complete."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
            if (summary) {
                summary.textContent = t("aiInvoiceReaderOcrFailed", "Invoice processing failed.");
            }
        } finally {
            setLoading(false);
        }
    }

    /*
     * Fix and save (#117): what was read can't be corrected or saved here, so the receipt is handed over to Invoice
     * products, which reads it into its editable draft. The hint says whether something needs fixing first.
     */
    function showFixAndSave(result) {
        if (!fixAndSaveButton) {
            return;
        }
        const validation = result.validation || {};
        const issues = Array.isArray(validation.issues) ? validation.issues : [];
        const status = result.status || validation.decision || "MANUAL_REVIEW";
        const problems = status !== "AUTO_IMPORT"
                || issues.some(issue => ["WARNING", "ERROR", "CRITICAL"].includes(String(issue.severity || "").toUpperCase()));
        if (fixHint) {
            fixHint.textContent = problems
                    ? t("aiInvoiceReaderFixHint", "Some values are missing or don't add up. Fix them and save the receipt in Invoice products.")
                    : t("aiInvoiceReaderSaveHint", "Check the values and save the receipt in Invoice products.");
            fixHint.classList.toggle("is-error", problems);
            fixHint.hidden = false;
        }
        fixAndSaveButton.hidden = false;
    }

    function hideFixAndSave() {
        if (fixAndSaveButton) {
            fixAndSaveButton.hidden = true;
        }
        if (fixHint) {
            fixHint.hidden = true;
            fixHint.textContent = "";
        }
    }

    async function fixAndSave() {
        const file = selectedFile();
        if (!file) {
            setStatus(t("aiInvoiceReaderChooseFile", "Choose an invoice file to analyze."), "error");
            return;
        }
        try {
            if (!window.invoiceHandover) {
                throw new Error("The handover is not available");
            }
            await window.invoiceHandover.keep(file);
        } catch (error) {
            setStatus(t("aiInvoiceReaderHandoverFailed", "The receipt couldn't be handed over. Open Invoice products and choose it there."), "error");
            return;
        }
        window.location.assign("/invoice-products?from=reader");
    }

    function selectedFile() {
        return fileInput.files && fileInput.files[0];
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
        preview.appendChild(previewHeader(file.name || t("aiInvoiceReaderPreview", "Preview"), previewUrl));
        if (file.type && file.type.startsWith("image/")) {
            const image = document.createElement("img");
            image.className = "invoice-image-preview";
            image.alt = file.name || t("aiInvoiceReaderPreview", "Preview");
            image.src = previewUrl;
            preview.appendChild(image);
        } else {
            const frame = document.createElement("iframe");
            frame.className = "invoice-pdf-preview-frame";
            frame.title = file.name || t("aiInvoiceReaderPdf", "PDF document");
            frame.src = previewUrl;
            preview.appendChild(frame);
        }
        preview.hidden = false;
    }

    function previewHeader(title, url) {
        const header = document.createElement("div");
        header.className = "invoice-preview-bar";
        header.innerHTML = `
            <strong>${escapeHtml(title)}</strong>
            <a class="secondary-action compact-action" href="${escapeHtml(url)}" target="_blank" rel="noopener">${escapeHtml(t("invoiceProductsOpen", "Open"))}</a>
        `;
        return header;
    }

    function renderOcrText(text) {
        if (!ocrText) {
            return;
        }
        ocrText.value = text || "";
        const characterCount = ocrText.value.length;
        if (!processingResult || processingResult.hidden) {
            summary.textContent = characterCount
                    ? t("aiInvoiceReaderOcrCharacters", "{count} character(s) extracted.").replace("{count}", characterCount)
                    : t("aiInvoiceReaderNoText", "No text was extracted.");
        }
    }

    function renderProcessingResult(result) {
        if (!processingResult) {
            return;
        }
        const draft = result.draft || {};
        const validation = result.validation || {};
        const status = result.status || validation.decision || "MANUAL_REVIEW";
        summary.textContent = `${status.replaceAll("_", " ")} · ${fieldText(draft.merchantName) || "Unknown merchant"} · ${moneyText(draft.total) || "No total"}`;

        const wrapper = document.createElement("div");
        wrapper.className = "invoice-result-stack";
        wrapper.innerHTML = `
            <div class="invoice-status-banner ${statusClass(status)}">
                <strong>${escapeHtml(status.replaceAll("_", " "))}</strong>
                <span>${escapeHtml((validation.decisionReasons || [])[0] || "Deterministic validation completed.")}</span>
            </div>
            <div class="invoice-result-grid">
                ${fieldCard("Merchant", fieldText(draft.merchantName), draft.merchantName)}
                ${fieldCard("Invoice", fieldText(draft.invoiceNumber), draft.invoiceNumber)}
                ${fieldCard("Date", fieldText(draft.invoiceDate), draft.invoiceDate)}
                ${fieldCard("Total", moneyText(draft.total), draft.total)}
                ${fieldCard("VAT", moneyText(draft.vatTotal), draft.vatTotal)}
                ${fieldCard("Payment", fieldText(draft.paymentMethod), draft.paymentMethod)}
            </div>
            <div class="invoice-section">
                <h3>Validation</h3>
                ${validationList(validation)}
            </div>
            <div class="invoice-section">
                <h3>Line items</h3>
                ${lineItemsTable(draft.lineItems || [])}
            </div>
            <details class="debug-details">
                <summary>Advanced/debug</summary>
                <dl class="debug-list">
                    <dt>Extraction method</dt><dd>${escapeHtml(draft.textExtractionMethod || "UNKNOWN")}</dd>
                    <dt>Preprocessing</dt><dd>${escapeHtml((draft.preprocessing || []).join(", ") || "None recorded")}</dd>
                    <dt>QR status</dt><dd>${escapeHtml(result.fiscal && result.fiscal.qrStatus || "NOT_RUN")}</dd>
                    <dt>ATCUD</dt><dd>${escapeHtml(fieldText(draft.atcud) || "Not detected")}</dd>
                    <dt>Merchant template</dt><dd>${escapeHtml(draft.merchantTemplate || "GENERIC")}</dd>
                    <dt>Local LLM</dt><dd>${escapeHtml(draft.localLlmStatus || "DISABLED")}</dd>
                </dl>
            </details>
        `;
        processingResult.replaceChildren(wrapper);
        processingResult.hidden = false;
    }

    function fieldCard(label, value, field) {
        const confidence = field && field.confidence ? field.confidence : "UNKNOWN";
        const sources = field && Array.isArray(field.sources) ? field.sources.join(", ") : "";
        return `
            <div class="invoice-field-card">
                <span>${escapeHtml(label)}</span>
                <strong>${escapeHtml(value || "Not detected")}</strong>
                <small>${escapeHtml(confidence)}${sources ? ` · ${escapeHtml(sources)}` : ""}</small>
            </div>
        `;
    }

    function validationList(validation) {
        const issues = validation.issues || [];
        const passed = validation.passedChecks || [];
        const issueRows = issues.map(issue => `<li class="${severityClass(issue.severity)}"><strong>${escapeHtml(issue.severity || "INFO")}</strong> ${escapeHtml(issue.message || issue.code || "")}</li>`).join("");
        const passedRows = passed.map(item => `<li class="validation-pass"><strong>PASS</strong> ${escapeHtml(item)}</li>`).join("");
        return `<ul class="validation-list">${passedRows}${issueRows || (!passedRows ? "<li>No validation details returned.</li>" : "")}</ul>`;
    }

    function lineItemsTable(items) {
        if (!items.length) {
            return `<p class="muted">No line items detected.</p>`;
        }
        const rows = items.map(item => `
            <tr>
                <td>${escapeHtml(fieldText(item.description) || "")}</td>
                <td>${escapeHtml(fieldText(item.quantity) || "")}</td>
                <td>${escapeHtml(moneyText(item.unitPrice) || "")}</td>
                <td>${escapeHtml(moneyText(item.lineTotal) || "")}</td>
            </tr>
        `).join("");
        return `<div class="responsive-table"><table><thead><tr><th>Description</th><th>Qty</th><th>Unit</th><th>Total</th></tr></thead><tbody>${rows}</tbody></table></div>`;
    }

    function fieldText(field) {
        if (!field || field.value === null || field.value === undefined || field.value === "") {
            return "";
        }
        return String(field.value);
    }

    function moneyText(field) {
        const value = fieldText(field);
        return value ? `€${value}` : "";
    }

    function statusClass(status) {
        if (status === "AUTO_IMPORT") return "is-auto";
        if (status === "IMPORT_DRAFT") return "is-draft";
        return "is-review";
    }

    function severityClass(severity) {
        if (severity === "CRITICAL" || severity === "ERROR") return "validation-error";
        if (severity === "WARNING") return "validation-warning";
        return "validation-info";
    }

    function isSupportedFile(file) {
        const name = (file.name || "").toLowerCase();
        return file.type === "application/pdf"
                || file.type === "image/jpeg"
                || file.type === "image/png"
                || file.type === "image/webp"
                || [".pdf", ".jpg", ".jpeg", ".png", ".webp"].some(ext => name.endsWith(ext));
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

    function setLoading(loading) {
        analyzeButton.disabled = loading;
        fileInput.disabled = loading;
        if (dropZone) {
            dropZone.classList.toggle("is-disabled", loading);
        }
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
        return String(value || "")
                .replaceAll("&", "&amp;")
                .replaceAll("<", "&lt;")
                .replaceAll(">", "&gt;")
                .replaceAll("\"", "&quot;")
                .replaceAll("'", "&#039;");
    }
})();

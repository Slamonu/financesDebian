(function () {
    const form = document.getElementById("invoiceProductForm");
    const fileInput = document.getElementById("invoiceImage");
    const statusText = document.getElementById("invoiceProductStatus");
    const output = document.getElementById("invoiceProductOutput");
    const copyButton = document.getElementById("copyInvoiceJson");
    const preview = document.getElementById("invoicePreview");
    const reviewPanel = document.getElementById("invoiceReviewPanel");
    const warningsPanel = document.getElementById("invoiceWarningsPanel");
    const fiscalPanel = document.getElementById("fiscalPanel");
    const lineItemsPanel = document.getElementById("lineItemsPanel");
    const taxPaymentsPanel = document.getElementById("taxPaymentsPanel");
    const unclassifiedRowsPanel = document.getElementById("unclassifiedRowsPanel");
    const debugPanel = document.getElementById("debugPanel");
    let previewUrl = null;
    let latestResult = null;

    if (!form) {
        return;
    }

    if (fileInput) {
        fileInput.addEventListener("change", () => renderPreview(fileInput.files && fileInput.files[0]));
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();

        const token = window.financeAuth && window.financeAuth.getToken();
        if (!token) {
            setStatus("Authentication is required.", "error");
            return;
        }

        const formData = new FormData(form);
        setStatus("Extracting document...", "success");
        setOutput("{}");
        clearReview();

        try {
            const response = await fetch("/api/invoices/product-listing", {
                method: "POST",
                headers: {
                    "Authorization": `Bearer ${token}`
                },
                body: formData
            });
            const contentType = response.headers.get("content-type") || "";
            const body = contentType.includes("application/json") ? await response.json() : await response.text();

            if (response.status === 401 && window.financeAuth) {
                window.financeAuth.handleUnauthorized();
                throw new Error("Authentication expired");
            }

            if (!response.ok) {
                throw new Error(body && body.message ? body.message : `Request failed ${response.status}`);
            }

            latestResult = body;
            setOutput(JSON.stringify(body, null, 2));
            renderReview(body);
            setStatus(statusForResult(body), body.review && body.review.required ? "error" : "success");
        } catch (error) {
            setStatus(error.message, "error");
            setOutput("{}");
            clearReview();
        }
    });

    if (copyButton) {
        copyButton.addEventListener("click", async () => {
            const json = output.textContent.trim();
            if (!json || json === "{}") {
                return;
            }

            try {
                await copyText(json);
                showCopiedState();
            } catch (error) {
                setStatus("Could not copy JSON.", "error");
            }
        });
    }

    function renderPreview(file) {
        if (!preview) {
            return;
        }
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
        if (file.type === "application/pdf") {
            const frame = document.createElement("iframe");
            frame.title = "Uploaded PDF";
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

    function renderReview(result) {
        if (!result) {
            clearReview();
            return;
        }

        show(reviewPanel, true);
        setText("reviewState", `${valueAt(result, "review.state") || "EXTRACTED"} · overall ${formatConfidence(valueAt(result, "confidence.overall.confidence"))}`);
        setText("reviewState", `${valueAt(result, "review.state") || "EXTRACTED"} - overall ${formatConfidence(valueAt(result, "confidence.overall.confidence"))}`);
        setInput("reviewMerchant", valueAt(result, "merchant.name"));
        setInput("reviewDocumentType", valueAt(result, "document.type"));
        setInput("reviewDocumentNumber", valueAt(result, "document.number"));
        setInput("reviewIssueDate", valueAt(result, "document.issueDate"));
        setInput("reviewCurrency", valueAt(result, "document.currency"));
        setInput("reviewGrossTotal", valueAt(result, "amounts.grossTotal"));
        setInput("reviewAmountPaid", valueAt(result, "amounts.amountPaid"));
        setInput("reviewTaxTotal", valueAt(result, "amounts.taxTotal"));
        setInput("reviewNetTotal", valueAt(result, "amounts.netTotal"));
        setInput("reviewDiscountTotal", valueAt(result, "amounts.discountTotal"));
        setInput("reviewFeeTotal", valueAt(result, "amounts.feeTotal"));
        setInput("reviewBalanceDue", valueAt(result, "amounts.balanceDue"));

        renderConfidence(result.confidence || {});
        renderValidation(result.validation || null);
        renderWarnings(result.warnings || []);
        renderFiscal(result.fiscal || {});
        renderLineItems(result.lineItems || []);
        renderTaxBreakdown(result.taxes || []);
        renderAdjustments(result.adjustments || []);
        renderPayments(result.payments || []);
        renderPaymentInstructions(result.paymentInstructions || []);
        renderUnclassifiedRows(result.unclassifiedRows || []);
        renderDebug(result);
        updateReconciliation();

        document.querySelectorAll(".review-input, .line-total-input").forEach(input => {
            input.oninput = updateReconciliation;
        });
    }

    function clearReview() {
        latestResult = null;
        [reviewPanel, warningsPanel, fiscalPanel, lineItemsPanel, taxPaymentsPanel, unclassifiedRowsPanel, debugPanel].forEach(panel => show(panel, false));
    }

    function renderConfidence(confidence) {
        const container = document.getElementById("confidenceSummary");
        if (!container) {
            return;
        }
        container.replaceChildren();
        ["criticalFields", "amounts", "lineItems", "payment", "classification", "overall"].forEach(key => {
            const score = confidence[key] && typeof confidence[key].confidence === "number" ? confidence[key].confidence : null;
            const reasons = confidence[key] && Array.isArray(confidence[key].reasons) ? confidence[key].reasons : [];
            const item = document.createElement("div");
            item.className = "confidence-item";
            item.innerHTML = `
                <span>${escapeHtml(labelFor(key))}</span>
                <strong>${escapeHtml(formatConfidence(score))}</strong>
                <div class="confidence-meter"><span style="width: ${score === null ? 0 : Math.round(score * 100)}%"></span></div>
                <small>${escapeHtml(reasons.slice(0, 3).join(", "))}</small>
            `;
            container.appendChild(item);
        });
    }

    function renderValidation(validation) {
        const panel = document.getElementById("validationPanel");
        const status = document.getElementById("validationStatus");
        const body = document.getElementById("validationChecksBody");
        if (!panel || !status || !body) {
            return;
        }
        const checks = validation && Array.isArray(validation.checks) ? validation.checks : [];
        show(panel, Boolean(validation));
        setText("validationStatus", validation ? `Arithmetic ${validation.arithmeticStatus || "UNKNOWN"}` : "");
        body.replaceChildren();
        if (!checks.length) {
            appendEmptyRow(body, 6, "No validation checks");
            return;
        }
        checks.forEach(check => {
            const row = document.createElement("tr");
            row.innerHTML = `
                <td>${escapeHtml(check.code || "")}</td>
                <td><span class="status-pill ${escapeHtml(statusClass(check.status))}">${escapeHtml(check.status || "")}</span></td>
                <td>${escapeHtml(formatMoneyValue(check.expected))}</td>
                <td>${escapeHtml(formatMoneyValue(check.actual))}</td>
                <td>${escapeHtml(formatMoneyValue(check.difference))}</td>
                <td>${escapeHtml((check.reasons || []).join(", "))}</td>
            `;
            body.appendChild(row);
        });
    }

    function renderWarnings(warnings) {
        show(warningsPanel, warnings.length > 0);
        const container = document.getElementById("invoiceWarnings");
        if (!container) {
            return;
        }
        container.replaceChildren();
        warnings.forEach(warning => {
            const item = document.createElement("article");
            item.className = `warning-item severity-${String(warning.severity || "INFO").toLowerCase()}`;
            item.innerHTML = `
                <strong>${escapeHtml(warning.code || "WARNING")}</strong>
                <span>${escapeHtml(warning.severity || "INFO")}</span>
                <p>${escapeHtml(warning.message || "")}</p>
                <small>${escapeHtml(warning.reviewAction || "")}</small>
            `;
            container.appendChild(item);
        });
    }

    function renderFiscal(fiscal) {
        const container = document.getElementById("fiscalSummary");
        if (!container) {
            return;
        }
        const pairs = [
            ["Issuer NIF", fiscal.issuerNif],
            ["Customer NIF", fiscal.customerNif],
            ["ATCUD", fiscal.atcud],
            ["Software certificate", fiscal.softwareCertificateNumber],
            ["QR status", fiscal.qrDecodeStatus],
            ["Confidence", formatConfidence(fiscal.confidence)],
            ["Evidence", formatList(fiscal.evidenceIds)]
        ];
        const hasFiscalValue = pairs.some(([, value]) => value !== null && value !== undefined && value !== "" && value !== "-");
        show(fiscalPanel, hasFiscalValue);
        container.replaceChildren();
        pairs.forEach(([label, value]) => {
            const item = document.createElement("div");
            item.className = "key-value-item";
            item.innerHTML = `
                <span>${escapeHtml(label)}</span>
                <strong>${escapeHtml(value == null || value === "" ? "-" : value)}</strong>
            `;
            container.appendChild(item);
        });
    }

    function renderLineItems(items) {
        show(lineItemsPanel, true);
        const body = document.getElementById("lineItemsBody");
        if (!body) {
            return;
        }
        body.replaceChildren();
        if (!items.length) {
            appendEmptyRow(body, 10, "No reliable line items");
            return;
        }
        items.forEach((item, index) => {
            const row = document.createElement("tr");
            row.dataset.itemRow = "true";
            row.innerHTML = `
                <td>${escapeHtml(item.type || "")}</td>
                <td><input class="inline-input" value="${escapeHtml(item.name || "")}"></td>
                <td><input class="inline-input" type="number" step="0.001" value="${escapeHtml(item.quantity ?? "")}"></td>
                <td><input class="inline-input" value="${escapeHtml(item.unit || "")}"></td>
                <td><input class="inline-input" type="number" step="0.0001" value="${escapeHtml(item.unitPrice ?? "")}"></td>
                <td><input class="inline-input line-total-input" type="number" step="0.01" value="${escapeHtml(item.printedLineTotal ?? item.grossAmount ?? "")}"></td>
                <td>${escapeHtml(item.taxRate ?? "")}</td>
                <td>${escapeHtml(formatConfidence(item.confidence))}</td>
                <td><small>${escapeHtml(formatList(item.evidenceIds))}</small></td>
                <td class="actions-column"><div class="table-action-row">
                    <button class="secondary-action compact-action" type="button" data-remove-item="${index}">Not a product</button>
                </div></td>
            `;
            body.appendChild(row);
        });
        body.querySelectorAll("[data-remove-item]").forEach(button => {
            button.addEventListener("click", event => {
                event.currentTarget.closest("tr").remove();
                updateReconciliation();
            });
        });
    }

    function renderTaxBreakdown(taxes) {
        show(taxPaymentsPanel, true);
        const body = document.getElementById("taxBreakdownBody");
        if (!body) {
            return;
        }
        body.replaceChildren();
        if (!taxes.length) {
            appendEmptyRow(body, 7, "No tax rows");
            return;
        }
        taxes.forEach(tax => {
            const row = document.createElement("tr");
            row.innerHTML = `
                <td>${escapeHtml(tax.jurisdiction ?? "")}</td>
                <td>${escapeHtml(tax.rateType ?? "")}</td>
                <td>${escapeHtml(tax.rate ?? "")}</td>
                <td>${escapeHtml(tax.taxableBase ?? "")}</td>
                <td>${escapeHtml(tax.taxAmount ?? "")}</td>
                <td>${escapeHtml(formatConfidence(tax.confidence))}</td>
                <td><small>${escapeHtml(formatList(tax.evidenceIds))}</small></td>
            `;
            body.appendChild(row);
        });
    }

    function renderAdjustments(adjustments) {
        const body = document.getElementById("adjustmentsBody");
        if (!body) {
            return;
        }
        body.replaceChildren();
        if (!adjustments.length) {
            appendEmptyRow(body, 5, "No adjustments");
            return;
        }
        adjustments.forEach(adjustment => {
            const row = document.createElement("tr");
            row.innerHTML = `
                <td>${escapeHtml(adjustment.type || "")}</td>
                <td>${escapeHtml(adjustment.description || "")}</td>
                <td>${escapeHtml(formatMoneyValue(adjustment.amount))}</td>
                <td>${escapeHtml(formatConfidence(adjustment.confidence))}</td>
                <td><small>${escapeHtml(formatList(adjustment.evidenceIds))}</small></td>
            `;
            body.appendChild(row);
        });
    }

    function renderPayments(payments) {
        const body = document.getElementById("paymentsBody");
        if (!body) {
            return;
        }
        body.replaceChildren();
        if (!payments.length) {
            appendEmptyRow(body, 6, "No payments");
            return;
        }
        payments.forEach(payment => {
            const reference = payment.authorizationReference || payment.reference || payment.cardLastFourDigits || "";
            const row = document.createElement("tr");
            row.innerHTML = `
                <td>${escapeHtml(payment.type || "")}</td>
                <td>${escapeHtml(payment.status || "")}</td>
                <td>${escapeHtml(formatMoneyValue(payment.amount))}</td>
                <td>${escapeHtml(formatConfidence(payment.confidence))}</td>
                <td>${escapeHtml(reference)}</td>
                <td><small>${escapeHtml(formatList(payment.evidenceIds))}</small></td>
            `;
            body.appendChild(row);
        });
    }

    function renderPaymentInstructions(instructions) {
        const body = document.getElementById("paymentInstructionsBody");
        if (!body) {
            return;
        }
        body.replaceChildren();
        if (!instructions.length) {
            appendEmptyRow(body, 6, "No payment instructions");
            return;
        }
        instructions.forEach(instruction => {
            const row = document.createElement("tr");
            row.innerHTML = `
                <td>${escapeHtml(instruction.type || "")}</td>
                <td>${escapeHtml(instruction.entity || "")}</td>
                <td>${escapeHtml(instruction.reference || "")}</td>
                <td>${escapeHtml(formatMoneyValue(instruction.amount))}</td>
                <td>${escapeHtml(instruction.status || "")}</td>
                <td>${escapeHtml(formatConfidence(instruction.confidence))}</td>
            `;
            body.appendChild(row);
        });
    }

    function renderUnclassifiedRows(rows) {
        show(unclassifiedRowsPanel, rows.length > 0);
        const container = document.getElementById("unclassifiedRows");
        if (!container) {
            return;
        }
        container.replaceChildren();
        rows.slice(0, 60).forEach(row => {
            const item = document.createElement("article");
            item.className = "row-review-item";
            item.innerHTML = `
                <p>${escapeHtml(row.rawText || "")}</p>
                <div class="table-action-row">
                    <button class="secondary-action compact-action" type="button">Mark as payment</button>
                    <button class="secondary-action compact-action" type="button">Mark as tax summary</button>
                    <button class="secondary-action compact-action" type="button">Ignore</button>
                </div>
            `;
            item.querySelectorAll("button").forEach(button => {
                button.addEventListener("click", () => {
                    item.classList.add("is-corrected");
                    button.disabled = true;
                });
            });
            container.appendChild(item);
        });
    }

    function renderDebug(result) {
        show(debugPanel, true);
        setText("rawTextDebug", valueAt(result, "evidence.rawText") || "");
        setText("normalizedTextDebug", valueAt(result, "evidence.normalizedText") || "");
        setText("qrDebug", JSON.stringify({
            qrDecodeStatus: valueAt(result, "fiscal.qrDecodeStatus"),
            qrRawText: valueAt(result, "fiscal.qrRawText")
        }, null, 2));
        setText("rowsDebug", JSON.stringify(valueAt(result, "evidence.rows") || [], null, 2));
        setText("rowClassificationsDebug", JSON.stringify(valueAt(result, "evidence.rowClassifications") || [], null, 2));
        setText("fieldEvidenceDebug", JSON.stringify(valueAt(result, "evidence.fields") || [], null, 2));
        setText("candidatesDebug", JSON.stringify(valueAt(result, "evidence.candidates") || [], null, 2));
        setText("ocrAttemptsDebug", JSON.stringify(valueAt(result, "extraction.ocr") || {}, null, 2));
    }

    function updateReconciliation() {
        const container = document.getElementById("reconciliationSummary");
        if (!container) {
            return;
        }
        const itemTotal = collectLineItemTotals();
        const grossTotal = parseMoney(valueOfInput("reviewGrossTotal"));
        const taxTotal = parseMoney(valueOfInput("reviewTaxTotal"));
        const netTotal = parseMoney(valueOfInput("reviewNetTotal"));
        const paymentTotal = parseMoney(valueOfInput("reviewAmountPaid"));
        let calculatedTotal = null;
        let calculatedSource = "not enough data";
        if (Number.isFinite(netTotal) && Number.isFinite(taxTotal)) {
            calculatedTotal = netTotal + taxTotal;
            calculatedSource = "net + tax";
        } else if (itemTotal.knownCount > 0 && itemTotal.missingCount === 0) {
            calculatedTotal = itemTotal.sum;
            calculatedSource = "line items";
        }
        const difference = Number.isFinite(grossTotal) && calculatedTotal !== null ? calculatedTotal - grossTotal : null;
        const differenceClass = difference === null
                ? "is-incomplete"
                : Math.abs(difference) <= 0.02 ? "is-balanced" : "is-unbalanced";
        const backendStatus = valueAt(latestResult, "validation.arithmeticStatus") || "UNKNOWN";
        container.innerHTML = `
            <span>Backend: <strong>${escapeHtml(backendStatus)}</strong></span>
            <span>Items: <strong>${escapeHtml(formatAggregate(itemTotal))}</strong></span>
            <span>Tax: <strong>${Number.isFinite(taxTotal) ? formatMoney(taxTotal) : "-"}</strong></span>
            <span>Calculated: <strong>${calculatedTotal === null ? "Not enough data" : formatMoney(calculatedTotal)}</strong> <small>${escapeHtml(calculatedSource)}</small></span>
            <span>Printed: <strong>${Number.isFinite(grossTotal) ? formatMoney(grossTotal) : "-"}</strong></span>
            <span>Paid: <strong>${Number.isFinite(paymentTotal) ? formatMoney(paymentTotal) : "-"}</strong></span>
            <span class="${differenceClass}">Difference: <strong>${difference === null ? "Not enough data" : formatMoney(difference)}</strong></span>
        `;
    }

    function statusForResult(result) {
        if (result.review && result.review.required) {
            const reasons = Array.isArray(result.review.reasons) && result.review.reasons.length
                    ? ` (${result.review.reasons.slice(0, 2).join(", ")})`
                    : "";
            return `Extraction needs review${reasons}.`;
        }
        return "Document extracted.";
    }

    function collectLineItemTotals() {
        return Array.from(document.querySelectorAll(".line-total-input")).reduce((aggregate, input) => {
            const rawValue = input.value == null ? "" : String(input.value).trim();
            const value = parseMoney(rawValue);
            aggregate.totalCount += 1;
            if (rawValue === "" || !Number.isFinite(value)) {
                aggregate.missingCount += 1;
            } else {
                aggregate.knownCount += 1;
                aggregate.sum += value;
            }
            return aggregate;
        }, {sum: 0, knownCount: 0, missingCount: 0, totalCount: 0});
    }

    function formatAggregate(aggregate) {
        if (!aggregate || aggregate.totalCount === 0) {
            return "-";
        }
        if (aggregate.knownCount === 0) {
            return `Unknown (${aggregate.missingCount} missing)`;
        }
        if (aggregate.missingCount > 0) {
            return `${formatMoney(aggregate.sum)} known + ${aggregate.missingCount} unknown`;
        }
        return formatMoney(aggregate.sum);
    }

    function formatMoneyValue(value) {
        const parsed = parseMoney(value);
        if (!Number.isFinite(parsed)) {
            return "-";
        }
        return formatMoney(parsed);
    }

    function formatList(values) {
        return Array.isArray(values) && values.length ? values.join(", ") : "-";
    }

    function statusClass(status) {
        return `status-${String(status || "unknown").toLowerCase().replace(/[^a-z0-9]+/g, "-")}`;
    }

    function appendEmptyRow(body, colspan, text) {
        const row = document.createElement("tr");
        row.innerHTML = `<td colspan="${colspan}">${escapeHtml(text)}</td>`;
        body.appendChild(row);
    }

    function setOutput(value) {
        output.textContent = value;
        if (copyButton) {
            copyButton.disabled = !value || value.trim() === "{}";
        }
    }

    async function copyText(value) {
        if (navigator.clipboard && window.isSecureContext) {
            await navigator.clipboard.writeText(value);
            return;
        }

        const textarea = document.createElement("textarea");
        textarea.value = value;
        textarea.setAttribute("readonly", "");
        textarea.className = "clipboard-fallback";
        document.body.appendChild(textarea);
        textarea.select();
        const copied = document.execCommand("copy");
        textarea.remove();

        if (!copied) {
            throw new Error("Copy failed");
        }
    }

    function showCopiedState() {
        if (!copyButton) {
            return;
        }

        copyButton.textContent = "Copied";
        setStatus("JSON copied.", "success");
        window.setTimeout(() => {
            copyButton.textContent = "Copy";
        }, 1400);
    }

    function setStatus(message, type) {
        if (!statusText) {
            return;
        }
        statusText.textContent = message;
        statusText.classList.toggle("is-error", type === "error");
        statusText.classList.toggle("is-success", type === "success");
    }

    function valueAt(object, path) {
        return path.split(".").reduce((value, key) => value && value[key] !== undefined ? value[key] : null, object);
    }

    function valueOfInput(id) {
        const input = document.getElementById(id);
        return input ? input.value : "";
    }

    function setInput(id, value) {
        const input = document.getElementById(id);
        if (input) {
            input.value = value == null ? "" : value;
        }
    }

    function setText(id, value) {
        const element = document.getElementById(id);
        if (element) {
            element.textContent = value == null ? "" : value;
        }
    }

    function show(element, visible) {
        if (element) {
            element.hidden = !visible;
        }
    }

    function labelFor(key) {
        return key.replace(/[A-Z]/g, letter => ` ${letter.toLowerCase()}`).replace(/^./, letter => letter.toUpperCase());
    }

    function formatConfidence(value) {
        if (typeof value !== "number") {
            return "-";
        }
        return `${Math.round(value * 100)}%`;
    }

    function parseMoney(value) {
        if (value == null) {
            return NaN;
        }
        const text = String(value).trim();
        if (text === "") {
            return NaN;
        }
        return Number(text.replace(",", "."));
    }

    function formatMoney(value) {
        if (!Number.isFinite(value)) {
            return "-";
        }
        return value.toFixed(2);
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

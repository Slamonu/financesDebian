(function () {
    const i18n = window.financeI18n || {locale: "en", messages: {}};
    const messages = i18n.messages || {};
    const form = document.getElementById("aiInvoiceReaderForm");
    const fileInput = document.getElementById("aiInvoiceImage");
    const dropZone = document.getElementById("aiInvoiceDropZone");
    const preview = document.getElementById("aiInvoicePreview");
    const statusText = document.getElementById("aiInvoiceReaderStatus");
    const summary = document.getElementById("aiInvoiceReaderSummary");
    const rows = document.getElementById("aiInvoiceReaderRows");
    const analyzeButton = document.getElementById("aiInvoiceAnalyzeButton");
    let previewUrl = null;

    if (!form || !fileInput) {
        return;
    }

    fileInput.addEventListener("change", () => renderPreview(selectedFile()));
    form.addEventListener("submit", analyzeInvoice);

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
            setStatus(t("aiInvoiceReaderUnsupported", "Only PDF, JPEG, PNG, and WebP files are supported."), "error");
            return;
        }

        const formData = new FormData();
        formData.append("file", file);
        setLoading(true);
        setStatus(t("aiInvoiceReaderAnalyzing", "Analyzing invoice..."), "success");

        try {
            const response = await fetch("/api/ai/invoice-reader", {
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
            const items = body && Array.isArray(body.items) ? body.items : [];
            renderItems(items);
            setStatus(t("aiInvoiceReaderAnalyzed", "Invoice analyzed."), "success");
        } catch (error) {
            setStatus(error.message || t("requestFailed", "Request failed"), "error");
        } finally {
            setLoading(false);
        }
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
        if (file.type === "application/pdf") {
            const frame = document.createElement("iframe");
            frame.className = "invoice-pdf-preview-frame";
            frame.title = file.name || t("aiInvoiceReaderPdf", "PDF document");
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

    function previewHeader(title, url) {
        const header = document.createElement("div");
        header.className = "invoice-preview-bar";
        header.innerHTML = `
            <strong>${escapeHtml(title)}</strong>
            <a class="secondary-action compact-action" href="${escapeHtml(url)}" target="_blank" rel="noopener">${escapeHtml(t("invoiceProductsOpen", "Open"))}</a>
        `;
        return header;
    }

    function renderItems(items) {
        rows.replaceChildren();
        if (!items.length) {
            summary.textContent = t("aiInvoiceReaderNoReliableProducts", "No reliable products were detected. You can try another image.");
            const row = document.createElement("tr");
            row.innerHTML = `<td colspan="8">${escapeHtml(summary.textContent)}</td>`;
            rows.appendChild(row);
            return;
        }

        summary.textContent = t("aiInvoiceReaderDetectedCount", "{count} product line(s) detected.")
                .replace("{count}", items.length);
        items.forEach(item => {
            const row = document.createElement("tr");
            row.innerHTML = `
                <td><strong>${escapeHtml(item.description || "-")}</strong></td>
                <td>${escapeHtml(formatValue(item.quantity))}</td>
                <td>${escapeHtml(formatMoney(item.unitPrice))}</td>
                <td>${escapeHtml(formatMoney(item.lineTotal))}</td>
                <td>${escapeHtml(formatPercent(item.vatRate))}</td>
                <td>${escapeHtml(formatMoney(item.discount))}</td>
                <td>${escapeHtml(item.productCode || "-")}</td>
                <td>${escapeHtml(formatConfidence(item.confidence))}</td>
            `;
            rows.appendChild(row);
        });
    }

    function isSupportedFile(file) {
        return ["application/pdf", "image/jpeg", "image/png", "image/webp"].includes(file.type);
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

    function formatValue(value) {
        return value == null ? "-" : value;
    }

    function formatMoney(value) {
        return value == null ? "-" : Number(value).toLocaleString(i18n.locale || undefined, {
            minimumFractionDigits: 2,
            maximumFractionDigits: 4
        });
    }

    function formatPercent(value) {
        return value == null ? "-" : `${value}%`;
    }

    function formatConfidence(value) {
        if (value == null) {
            return "-";
        }
        return `${Math.round(Number(value) * 100)}%`;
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

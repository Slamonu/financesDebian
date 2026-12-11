package pt.finances.management.invoice.ui;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceReviewUiContractTest {

    private static final Path TEMPLATE = Path.of("src/main/resources/templates/invoice-products.html");
    private static final Path JAVASCRIPT = Path.of("src/main/resources/static/js/invoice-products.js");
    private static final Path STYLES = Path.of("src/main/resources/static/css/styles.css");
    private static final Path SERVICE_WORKER = Path.of("src/main/resources/static/sw.js");

    @Test
    void invoiceProductPageRendersDocumentUploadProductEntryAndSavedDocuments() throws IOException {
        String template = read(TEMPLATE);

        assertThat(template).contains(
                "th:text=\"#{invoiceProducts.title}\"",
                "id=\"invoiceProductsForm\"",
                "id=\"invoiceProductFile\"",
                "accept=\"application/pdf,image/png,image/jpeg,image/webp\"",
                "id=\"invoiceProductPreview\"",
                "id=\"invoiceProductRowsForm\"",
                "id=\"invoiceProductRows\"",
                "id=\"addInvoiceProductRow\"",
                "id=\"invoiceProductsTableBody\"",
                "id=\"invoiceProductViewDialog\"",
                "id=\"invoiceProductSavedPreview\""
        );
        assertThat(template).contains(
                "th:text=\"#{invoiceProducts.documentSection}\"",
                "th:text=\"#{invoiceProducts.productsSection}\"",
                "th:text=\"#{invoiceProducts.savedDocuments}\"",
                "th:text=\"#{invoiceProducts.selectedInvoice}\""
        );
    }

    @Test
    void invoiceProductJavascriptCreatesDocumentsWithJwtAndMultipartPayload() throws IOException {
        String javascript = read(JAVASCRIPT);

        assertThat(javascript).contains(
                "new FormData()",
                "formData.append(\"file\", file)",
                "formData.append(\"products\", JSON.stringify(products))",
                "fetch(\"/api/invoice-products\"",
                "method: \"POST\"",
                "headers: {\"Authorization\": `Bearer ${token}`}",
                "body: formData"
        );
        assertThat(javascript).contains(
                "if (response.status === 401 && window.financeAuth)",
                "window.financeAuth.handleUnauthorized()",
                "readResponseBody(response)"
        );
    }

    @Test
    void invoiceProductRowsUseConfiguredUnitsAndDerivedTotals() throws IOException {
        String javascript = read(JAVASCRIPT);
        String i18nFragment = read(Path.of("src/main/resources/templates/fragments/i18n/messages.html"));
        String styles = read(STYLES);

        assertThat(javascript).contains(
                "await loadUnits()",
                "fetch(\"/api/units\"",
                "<select data-product-field=\"unit\" required>",
                "function unitOptionsHtml",
                "data-product-field=\"quantity\" type=\"number\" min=\"0.0001\" step=\"0.0001\" required",
                "data-product-field=\"unitPrice\" type=\"number\" min=\"0.0001\" step=\"0.0001\" required",
                "class=\"derived-input\" data-product-field=\"totalPrice\" type=\"number\" min=\"0.01\" step=\"0.01\" readonly",
                "function updateRowTotal",
                "function calculatedRowTotal",
                "Math.round((quantity * unitPrice + Number.EPSILON) * 100) / 100"
        );
        assertThat(javascript).doesNotContain("<input data-product-field=\"unit\" type=\"text\"");
        assertThat(i18nFragment).contains(
                "invoiceProductsSelectUnit",
                "invoiceProductsUnitRequired",
                "invoiceProductsQuantityUnitPriceRequired",
                "invoiceProductsUnitsRequired"
        );
        assertThat(styles).contains(".invoice-product-grid .derived-input");
    }

    @Test
    void invoiceProductListSupportsViewAndDeleteWorkflows() throws IOException {
        String javascript = read(JAVASCRIPT);

        assertThat(javascript).contains(
                "async function loadDocuments()",
                "renderDocuments(Array.isArray(body) ? body : [])",
                "data-view-document",
                "viewSavedDocument(doc)",
                "renderDocumentDetails(savedDocument)",
                "fetch(`/api/invoice-products/${encodeURIComponent(savedDocument.id)}/file`",
                "data-delete-document",
                "deleteDocument(doc.id)",
                "method: \"DELETE\""
        );
        assertThat(javascript).doesNotContain("data-preview-document", "previewSavedDocument");
        // A parameter named `document` shadows window.document and broke the saved list rendering (#68).
        assertThat(javascript).doesNotContain("documents.forEach(document =>", "function renderDocumentDetails(document)");
    }

    /** Issue #106: a thumbnail per saved invoice, fetched with the login token, and View in a popup. */
    @Test
    void savedInvoicesShowThumbnailsAndOpenInAViewPopup() throws IOException {
        String javascript = read(JAVASCRIPT);
        String template = read(TEMPLATE);
        String styles = read(STYLES);

        assertThat(javascript).contains(
                "/thumbnail`",
                "data-document-thumb",
                "IntersectionObserver",
                "viewDialog.showModal()"
        );
        assertThat(template).contains(
                "<dialog class=\"invoice-view-dialog\" id=\"invoiceProductViewDialog\"",
                "data-close-view"
        );
        assertThat(styles).contains(".invoice-view-dialog", ".invoice-document-thumb");
    }

    /** Issue #110: the invoice total, the check of the lines against it, and the confirmation of a difference. */
    @Test
    void invoiceTotalIsEnteredAndCheckedAgainstTheLines() throws IOException {
        String template = read(TEMPLATE);

        assertThat(template).contains(
                "th:text=\"#{invoiceProducts.invoiceTotal}\"",
                "id=\"invoiceProductInvoiceTotal\"",
                "id=\"invoiceTotalCheck\"",
                "id=\"invoiceTotalCheckSummary\"",
                "id=\"invoiceTotalAcceptMismatch\"",
                "id=\"invoiceTotalMismatchNote\"",
                "th:text=\"#{invoiceProducts.acceptTotalMismatch}\"",
                "th:text=\"#{invoiceProducts.totalMismatchNote}\""
        );
    }

    /** Issue #107: the saved documents use the same page size select and Previous/Next bar as Expenses. */
    @Test
    void savedInvoicesArePaginated() throws IOException {
        String template = read(TEMPLATE);

        assertThat(template).contains(
                "data-page-size-for=\"invoiceProductsTableBody\"",
                "data-page-prev-for=\"invoiceProductsTableBody\"",
                "data-page-info-for=\"invoiceProductsTableBody\"",
                "data-page-next-for=\"invoiceProductsTableBody\""
        );
    }

    @Test
    void documentPreviewHandlesPdfAndImagesForCurrentInvoiceProductPage() throws IOException {
        String javascript = read(JAVASCRIPT);
        String styles = read(STYLES);

        assertThat(javascript).contains(
                "file.type === \"application/pdf\"",
                "document.createElement(\"iframe\")",
                "invoice-pdf-preview-frame",
                "savedDocument.contentType === \"application/pdf\"",
                "String(savedDocument.contentType || \"\").startsWith(\"image/\")"
        );
        assertThat(styles).contains(
                ".invoice-preview",
                ".invoice-preview img",
                ".invoice-pdf-preview-frame"
        );
    }

    @Test
    void serviceWorkerCachesCurrentAppShellIncludingInvoiceProductsAndAiReader() throws IOException {
        String serviceWorker = read(SERVICE_WORKER);

        assertThat(serviceWorker).contains(
                "my-wallet-pwa-v23",
                "\"/invoice-products\"",
                "\"/ai/invoice-reader\"",
                "\"/js/invoice-products.js\""
        );
    }

    @Test
    void serviceWorkerKeepsRuntimeApiCachingAndOfflineInvalidationBehavior() throws IOException {
        String serviceWorker = read(SERVICE_WORKER);

        assertThat(serviceWorker).contains(
                "const APP_SHELL_CACHE = `${CACHE_VERSION}:app-shell`",
                "const RUNTIME_CACHE = `${CACHE_VERSION}:runtime`",
                "const API_CACHE = `${CACHE_VERSION}:api`",
                "CLEAR_API_CACHE",
                "networkFirstPage(request)",
                "networkFirstApi(request)",
                "staleWhileRevalidate(request)",
                "apiCacheKey(request)",
                "stableDigest(authorization)",
                "withOfflineHeader(cachedResponse)"
        );
        assertThat(serviceWorker).contains(
                "url.pathname.startsWith(\"/api/\")",
                "request.mode === \"navigate\"",
                "SAME_ORIGIN_STATIC_PREFIXES.some(prefix => url.pathname.startsWith(prefix))"
        );
    }

    @Test
    void mobileCssStacksInvoiceProductControlsAndDetailPreview() throws IOException {
        String styles = read(STYLES);

        assertThat(styles).contains("@media (max-width: 980px)", "@media (max-width: 480px)");
        assertThat(styles).contains(
                ".invoice-product-grid",
                ".invoice-product-detail-grid",
                ".button-row"
        );
    }

    @Test
    void invoiceProductJavascriptRemainsSyntacticallyValid() throws Exception {
        assumeNodeIsAvailable();

        Process process = new ProcessBuilder("node", "--check", JAVASCRIPT.toString())
                .redirectErrorStream(true)
                .start();
        boolean exited = process.waitFor(Duration.ofSeconds(10).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        assertThat(exited).isTrue();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.exitValue()).as(output).isZero();
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static void assumeNodeIsAvailable() {
        try {
            Process process = new ProcessBuilder("node", "--version")
                    .redirectErrorStream(true)
                    .start();
            boolean exited = process.waitFor(Duration.ofSeconds(5).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
            Assumptions.assumeTrue(exited && process.exitValue() == 0, "Node is not available");
        } catch (IOException exception) {
            Assumptions.assumeTrue(false, "Node is not available");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            Assumptions.assumeTrue(false, "Interrupted while checking Node");
        }
    }
}

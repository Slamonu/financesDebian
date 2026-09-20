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
    private static final Path FUEL_FIXTURE = Path.of("src/test/resources/receipt-fixtures/noisy-portuguese-fuel-receipt-001/source.txt");

    @Test
    void primaryPurchaseReviewRendersPlainEditableTransactionFields() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains("Purchase", "reviewMerchantField", "reviewIssueDateField", "reviewCurrencyField");
        assertThat(template).contains("reviewGrossTotalField", "reviewAmountPaidField", "reviewPaymentMethodField");
        assertThat(template).contains("fragments/i18n/messages :: messages");
        assertThat(javascript).contains(
                "label: t(\"invoiceReviewMerchant\"",
                "label: t(\"invoiceReviewDate\"",
                "label: t(\"invoiceReviewCurrency\""
        );
        assertThat(javascript).contains(
                "label: t(\"invoiceReviewTotal\"",
                "label: t(\"invoiceReviewPaid\"",
                "label: t(\"invoiceReviewPaymentMethod\""
        );
        assertThat(javascript).doesNotContain("Gross total", "Amount paid", "Net total", "Tax total");
    }

    @Test
    void lineItemCardsExposeCompactEditablePurchaseFields() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains("lineItemSummaries", "lineItemsBody");
        assertThat(javascript).contains("purchase-item-card", "renderItemEditorField");
        assertThat(javascript).contains(
                "invoiceReviewProduct",
                "invoiceReviewQuantity",
                "invoiceReviewUnit",
                "invoiceReviewPricePerUnit",
                "invoiceReviewOriginalPrice",
                "invoiceReviewDiscount",
                "invoiceReviewFinalPrice",
                "line-total-input"
        );
    }

    @Test
    void invoiceReviewUsesTranslatedLabelsAndReferenceDropdowns() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains(
                "th:text=\"#{invoiceReview.heading}\"",
                "th:text=\"#{invoiceReview.reviewProducts}\"",
                "th:text=\"#{invoiceReview.addProduct}\"",
                "th:text=\"#{invoiceReview.saveWithoutProducts}\""
        );
        assertThat(javascript).contains(
                "const i18n = window.financeI18n",
                "function t(key, fallback)",
                "apiJson(\"/api/categories?type=EXPENSE\")",
                "apiJson(\"/api/units\")",
                "function renderExpenseCategoryOptions",
                "function unitSelectOptions",
                "function unitSelectValue",
                "function categorySelectValue",
                "function selectReviewValue",
                "function focusFirstQuickReviewField",
                "function focusFirstProductAttentionField",
                "return normalizeReferenceValue(value).replace(/[.\\s]/g, \"\")",
                "type: \"select\", kind: \"text\", options: unitSelectOptions",
                "type: \"select\", kind: \"text\", options: lineItemCategoryOptions",
                "renderReviewFieldInput(itemPath(item, \"category\"), item.category, {type: \"select\"",
                "data-category-input=\"true\""
        );
        assertThat(template).contains("<th th:text=\"#{dashboard.category}\">Category</th>");
        assertThat(javascript).doesNotContain("list=\"invoiceExpenseCategoryOptions\"", "confirmDisabled");
    }

    @Test
    void serviceWorkerCacheIsBumpedForInvoiceReviewStaticChanges() throws IOException {
        String serviceWorker = read(SERVICE_WORKER);

        assertThat(serviceWorker).contains("my-wallet-pwa-v6", "\"/invoice-products\"");
    }

    @Test
    void pdfPreviewDoesNotEmbedBrowserPdfViewerIframe() throws IOException {
        String javascript = read(JAVASCRIPT);
        String styles = read(STYLES);

        assertThat(javascript).contains("invoice-preview-pdf", "invoiceReviewOpenPdfPreview");
        assertThat(javascript).doesNotContain("document.createElement(\"iframe\")");
        assertThat(styles).contains(".invoice-preview-pdf");
        assertThat(styles).doesNotContain(".invoice-preview iframe");
    }

    @Test
    void productEditorExistsForEmptyExtractionAndAddsReviewedRows() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains("data-add-line-item", "saveWithoutProductsButton");
        assertThat(template).contains("th:text=\"#{invoiceReview.products}\"", "th:text=\"#{invoiceReview.saveWithoutProducts}\"");
        assertThat(javascript).contains(
                "let reviewedLineItems = []",
                "initializeReviewedLineItems(result.lineItems || [], result.products || [])",
                "reviewedLineItems = extractedLineItems(items, legacyProducts).map(materializeExtractedLineItem)",
                "function addBlankManualLineItem()",
                "reviewedLineItems.push(item)",
                "renderNoReliableItemsState()",
                "invoiceReviewNoReliableItems",
                "invoiceReviewAddProduct"
        );
    }

    @Test
    void extractionFailureStillStartsManualInvoiceReviewWorkflow() throws IOException {
        String javascript = read(JAVASCRIPT);

        assertThat(javascript).contains(
                "blankReviewResultForExtractionFailure(error)",
                "manual-review-after-extraction-failure",
                "lineItems: []",
                "products: []",
                "EXTRACTION_FAILED",
                "Enter invoice details and products manually",
                "renderReview(latestResult)"
        );
        assertThat(javascript).doesNotContain("throw new Error(\"No reliable items found\")");
    }

    @Test
    void reviewedInvoiceMetadataSeparatesReviewedItemsFromImmutableExtraction() throws IOException {
        String javascript = read(JAVASCRIPT);

        assertThat(javascript).contains(
                "reviewedInvoice",
                "reviewedLineItems: persistedItems.map(toReviewedLineItem)",
                "extractionRun",
                "immutable: true",
                "extractedLineItems: sourceItems",
                "extractedLineItemId: manual ? null",
                "confidence: manual ? null",
                "source: \"MANUALLY_ENTERED\"",
                "source: \"USER_REJECTED\""
        );
        assertThat(javascript).doesNotContain("confidence: 1.0", "confidence: 1");
    }

    @Test
    void reviewedTotalsAreCalculatedFromReviewedItemsNotExtractionArithmetic() throws IOException {
        String javascript = read(JAVASCRIPT);

        assertThat(javascript).contains(
                "reviewedTotalsReconciliation",
                "Reviewed items total",
                "Invoice total",
                "invoiceTotal - reviewedItemsTotal",
                "visibleReviewedLineItems().reduce"
        );
    }

    @Test
    void reviewStatesUsePlainLanguageAndSuggestionsAreActionable() throws IOException {
        String javascript = read(JAVASCRIPT);
        String styles = read(STYLES);

        assertThat(javascript).contains(
                "Confirmed",
                "invoiceReviewSuggestedByScan",
                "invoiceReviewCouldNotRead",
                "invoiceReviewEditedByYou",
                "data-accept-suggestion",
                "data-clear-field",
                "Other suggestions"
        );
        assertThat(styles).contains(
                ".review-field-control.state-accepted",
                ".review-field-control.state-suggested",
                ".review-field-control.state-unknown",
                ".review-field-control.state-user-confirmed"
        );
    }

    @Test
    void advancedSectionsKeepJsonValidationAndDebugCapabilitiesAvailable() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains("Invoice details", "Tax details", "Fiscal details", "Developer details");
        assertThat(template).contains(
                "invoiceProductOutput",
                "invoiceWarningsPanel",
                "validationPanel",
                "confidenceSummary",
                "reconciliationSummary",
                "rawTextDebug",
                "normalizedTextDebug",
                "rowsDebug",
                "rowClassificationsDebug",
                "reviewedFieldsDebug",
                "candidatesDebug",
                "candidateSummaryDebug",
                "targetedOcrDebug",
                "ocrAttemptsDebug",
                "unclassifiedRowsPanel"
        );
        assertThat(javascript).contains("function renderValidation", "function renderDebug", "function formatCandidateSummary");
    }

    @Test
    void paymentsAndPaymentInstructionsRemainSeparateInTheUi() throws IOException {
        String template = read(TEMPLATE);
        String javascript = read(JAVASCRIPT);

        assertThat(template).contains("paymentsBody", "paymentInstructionsBody", "paymentInstructionsSummary");
        assertThat(javascript).contains("renderPayments(result.payments || [])");
        assertThat(javascript).contains("renderPaymentInstructions(result.paymentInstructions || [])");
        assertThat(javascript).contains("renderPaymentInstructionsSummary(result.paymentInstructions || [])");
    }

    @Test
    void editingUpdatesReviewedStateWithoutMutatingTheRawExtractionResult() throws IOException {
        String javascript = read(JAVASCRIPT);

        assertThat(javascript).contains(
                "reviewedFields.set(path",
                "USER_EDITED_REVIEW_VALUE",
                "USER_ACCEPTED_REVIEW_SUGGESTION",
                "USER_CONFIRMED_DOCUMENT_REVIEW",
                "renderReviewedFieldsDebug()"
        );
        assertThat(javascript).doesNotContain("latestResult.lineItems[", "latestResult.amounts =", "latestResult.document =");
    }

    @Test
    void mobileCssStacksPrimaryReviewControlsAndKeepsSuggestionActionsVisible() throws IOException {
        String styles = read(STYLES);

        assertThat(styles).contains("@media (max-width: 980px)", "@media (max-width: 480px)");
        assertThat(styles).contains(".purchase-field-grid", ".purchase-total-grid", ".purchase-item-editor");
        assertThat(styles).contains(".suggestion-actions", "justify-content: flex-start");
    }

    @Test
    void existingFuelFixtureAndJavascriptRemainUsable() throws Exception {
        assertThat(Files.exists(FUEL_FIXTURE)).isTrue();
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

package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceProductPageContractTest {

    private static final Path JAVASCRIPT = Path.of("src/main/resources/static/js/invoice-products.js");
    private static final Path I18N_FRAGMENT = Path.of("src/main/resources/templates/fragments/i18n/messages.html");
    private static final Path STYLES = Path.of("src/main/resources/static/css/styles.css");

    @Test
    void invoiceProductUnitFieldUsesConfiguredUnitDropdown() throws IOException {
        String javascript = Files.readString(JAVASCRIPT, StandardCharsets.UTF_8);
        String i18nFragment = Files.readString(I18N_FRAGMENT, StandardCharsets.UTF_8);

        assertThat(javascript).contains(
                "fetch(\"/api/units\"",
                "<select data-product-field=\"unit\" required>",
                "function unitOptionsHtml",
                "invoiceProductsSelectUnit",
                "invoiceProductsUnitRequired",
                "invoiceProductsUnitsRequired"
        );
        assertThat(javascript).doesNotContain("<input data-product-field=\"unit\" type=\"text\"");
        assertThat(i18nFragment).contains(
                "invoiceProductsSelectUnit",
                "invoiceProductsUnitRequired",
                "invoiceProductsUnitsRequired",
                "invoiceProductsUnitsLoadFailed"
        );
    }

    @Test
    void invoiceProductTotalPriceIsDerivedFromRequiredQuantityAndUnitPrice() throws IOException {
        String javascript = Files.readString(JAVASCRIPT, StandardCharsets.UTF_8);
        String i18nFragment = Files.readString(I18N_FRAGMENT, StandardCharsets.UTF_8);
        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);

        assertThat(javascript).contains(
                "data-product-field=\"quantity\" type=\"number\" min=\"0.0001\" step=\"0.0001\" required",
                "data-product-field=\"unitPrice\" type=\"number\" min=\"0.0001\" step=\"0.0001\" required",
                "class=\"derived-input\" data-product-field=\"totalPrice\" type=\"number\" min=\"0.01\" step=\"0.01\" readonly",
                "function updateRowTotal",
                "function calculatedRowTotal",
                "Math.round((quantity * unitPrice + Number.EPSILON) * 100) / 100",
                "invoiceProductsQuantityUnitPriceRequired"
        );
        assertThat(i18nFragment).contains(
                "invoiceProductsQuantityUnitPriceRequired",
                "invoiceProductsTotalMismatch"
        );
        assertThat(styles).contains(".invoice-product-grid .derived-input");
    }

    @Test
    void invoiceProductLinesAcceptAnOptionalDiscount() throws IOException {
        String javascript = Files.readString(JAVASCRIPT, StandardCharsets.UTF_8);
        String i18nFragment = Files.readString(I18N_FRAGMENT, StandardCharsets.UTF_8);
        String template = Files.readString(Path.of("src/main/resources/templates/invoice-products.html"), StandardCharsets.UTF_8);

        assertThat(javascript).contains(
                "data-product-field=\"discountAmount\" type=\"number\" min=\"0\" step=\"0.01\"",
                "discountAmount: numberValue(row, \"discountAmount\")",
                "product.discountAmount",
                "invoiceProductsDiscountInvalid"
        );
        assertThat(javascript).doesNotContain("data-product-field=\"discountAmount\" type=\"number\" min=\"0\" step=\"0.01\" required");
        assertThat(i18nFragment).contains("invoiceProductsDiscount", "invoiceProductsDiscountInvalid");
        assertThat(template).contains("#{invoiceProducts.discount}");
    }

    @Test
    void invoiceProductPageRequiresVendorAndPurchaseDate() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/invoice-products.html"), StandardCharsets.UTF_8);
        String javascript = Files.readString(JAVASCRIPT, StandardCharsets.UTF_8);
        String i18nFragment = Files.readString(I18N_FRAGMENT, StandardCharsets.UTF_8);

        assertThat(template).contains(
                "id=\"invoiceProductVendor\"",
                "id=\"invoiceProductPurchaseDate\" name=\"purchaseDate\" type=\"date\" required",
                "id=\"quickVendorForm\"",
                "#{invoiceProducts.vendor}",
                "#{invoiceProducts.purchaseDate}"
        );
        assertThat(javascript).contains(
                "fetch(\"/api/vendors\"",
                "formData.append(\"vendorId\", vendorSelect.value)",
                "formData.append(\"purchaseDate\", purchaseDateInput.value)",
                "invoiceProductsVendorRequired",
                "invoiceProductsPurchaseDateRequired",
                "function prefillDocumentFromDraft",
                "doc.vendorName",
                "doc.purchaseDate"
        );
        assertThat(i18nFragment).contains("invoiceProductsVendorRequired", "invoiceProductsPurchaseDateRequired");
    }

    @Test
    void savedDocumentsListDoesNotShadowTheGlobalDocumentObject() throws IOException {
        String javascript = Files.readString(JAVASCRIPT, StandardCharsets.UTF_8);

        assertThat(javascript).doesNotContain(
                "documents.forEach(document =>",
                "function previewSavedDocument(document)",
                "function renderSavedPreview(blob, document)",
                "function renderDocumentDetails(document)"
        );
    }

    @Test
    void invoiceProductPageSupportsReviewFirstImportDrafts() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/invoice-products.html"), StandardCharsets.UTF_8);
        String javascript = Files.readString(JAVASCRIPT, StandardCharsets.UTF_8);
        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);

        assertThat(template).contains(
                "id=\"extractInvoiceImportDraft\"",
                "id=\"invoiceImportDraftPanel\"",
                "id=\"applyInvoiceImportDraft\"",
                "id=\"invoiceImportDraftRaw\""
        );
        assertThat(javascript).contains(
                "fetch(\"/api/invoices/import-draft\"",
                "function renderImportDraft",
                "function applyImportDraftProducts",
                "function productFromDraftItem",
                "draft.rawOcrText"
        );
        assertThat(styles).contains(
                ".invoice-import-draft-panel",
                ".invoice-import-field-list",
                ".invoice-import-raw pre"
        );
    }

    private static final Path TEMPLATE = Path.of("src/main/resources/templates/invoice-products.html");

    @Test
    void takePhotoOpensThePhonesRearCamera() throws IOException {
        assertThat(Files.readString(TEMPLATE, StandardCharsets.UTF_8))
                .contains("<input id=\"invoiceProductPhoto\" type=\"file\" accept=\"image/*\" capture=\"environment\" hidden>");
    }

    @Test
    void takePhotoIsAButtonWithATranslatedLabel() throws IOException {
        assertThat(Files.readString(TEMPLATE, StandardCharsets.UTF_8))
                .contains("<button class=\"secondary-action compact-action take-photo-action\" id=\"takeInvoicePhoto\" type=\"button\" th:text=\"#{invoiceProducts.takePhoto}\">Take photo</button>");
    }

    @Test
    void takePhotoIsInPortuguese() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/messages_pt.properties"), StandardCharsets.UTF_8))
                .contains("invoiceProducts.takePhoto=Tirar foto");
    }

    @Test
    void takePhotoIsInEnglish() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/messages.properties"), StandardCharsets.UTF_8))
                .contains("invoiceProducts.takePhoto=Take photo");
    }

    @Test
    void takePhotoIsHiddenWhereThereIsAMouse() throws IOException {
        assertThat(Files.readString(STYLES, StandardCharsets.UTF_8))
                .contains("@media (hover: hover) and (pointer: fine) {\n    .take-photo-action {\n        display: none;");
    }
}

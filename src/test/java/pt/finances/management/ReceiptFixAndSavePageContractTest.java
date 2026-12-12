package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Issue #117: a receipt read on the AI Invoice Reader is fixed and saved in Invoice products, with its VAT total. */
class ReceiptFixAndSavePageContractTest {

    private static final Path READER = Path.of("src/main/resources/templates/ai-invoice-reader.html");
    private static final Path INVOICE_PRODUCTS = Path.of("src/main/resources/templates/invoice-products.html");
    private static final Path SERVICE_WORKER = Path.of("src/main/resources/static/sw.js");
    private static final Path I18N = Path.of("src/main/resources/templates/fragments/i18n/messages.html");
    private static final Path ENGLISH = Path.of("src/main/resources/messages.properties");
    private static final Path PORTUGUESE = Path.of("src/main/resources/messages_pt.properties");
    private static final Path STYLES = Path.of("src/main/resources/static/css/styles.css");
    private static final String HANDOVER_SCRIPT = "<script th:src=\"@{/js/invoice-handover.js(v=${appVersion})}\" defer></script>";

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    void theReaderOffersFixAndSave() throws IOException {
        assertThat(read(READER)).contains(
                "<button class=\"secondary-action\" id=\"aiInvoiceFixAndSave\" type=\"button\" hidden th:text=\"#{aiInvoiceReader.fixAndSave}\">Fix and save</button>");
    }

    @Test
    void theReaderSaysWhyToFixTheReceipt() throws IOException {
        assertThat(read(READER)).contains("<p class=\"status-text\" id=\"aiInvoiceFixHint\" hidden></p>");
    }

    @Test
    void theReaderLoadsTheHandover() throws IOException {
        assertThat(read(READER)).contains(HANDOVER_SCRIPT);
    }

    @Test
    void invoiceProductsLoadsTheHandover() throws IOException {
        assertThat(read(INVOICE_PRODUCTS)).contains(HANDOVER_SCRIPT);
    }

    @Test
    void theHandoverIsPartOfTheInstalledApp() throws IOException {
        assertThat(read(SERVICE_WORKER)).contains("\"/js/invoice-handover.js\",");
    }

    @Test
    void invoiceProductsHasAVatTotalField() throws IOException {
        assertThat(read(INVOICE_PRODUCTS)).contains(
                "<input id=\"invoiceProductVatTotal\" name=\"vatTotal\" type=\"number\" min=\"0\" step=\"0.01\"");
    }

    @Test
    void theVatTotalIsLabelledInEnglish() throws IOException {
        assertThat(read(ENGLISH)).contains("invoiceProducts.vatTotal=VAT total (optional)");
    }

    @Test
    void theVatTotalIsLabelledInPortuguese() throws IOException {
        assertThat(read(PORTUGUESE)).contains("invoiceProducts.vatTotal=Total de IVA (opcional)");
    }

    @Test
    void fixAndSaveIsInEnglish() throws IOException {
        assertThat(read(ENGLISH)).contains("aiInvoiceReader.fixAndSave=Fix and save");
    }

    @Test
    void fixAndSaveIsInPortuguese() throws IOException {
        assertThat(read(PORTUGUESE)).contains("aiInvoiceReader.fixAndSave=Corrigir e guardar");
    }

    @Test
    void aFieldTheReceiptDidNotGiveIsMarkedInEnglish() throws IOException {
        assertThat(read(ENGLISH)).contains("js.invoiceProductsNotRead=Not read from the receipt: fill it in.");
    }

    @Test
    void aFieldTheReceiptDidNotGiveIsMarkedInPortuguese() throws IOException {
        assertThat(read(PORTUGUESE)).contains("js.invoiceProductsNotRead=N\\u00e3o foi lido do tal\\u00e3o: preencha-o.");
    }

    @Test
    void theMarkReachesTheScript() throws IOException {
        assertThat(read(I18N)).contains("invoiceProductsNotRead: /*[[#{js.invoiceProductsNotRead}]]*/");
    }

    @Test
    void aMarkedFieldStandsOut() throws IOException {
        assertThat(read(STYLES)).contains(".field-missing-hint {");
    }
}

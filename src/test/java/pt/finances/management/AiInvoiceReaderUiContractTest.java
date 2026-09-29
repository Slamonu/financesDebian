package pt.finances.management;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AiInvoiceReaderUiContractTest {

    private static final Path SIDEBAR = Path.of("src/main/resources/templates/fragments/home/sidebar.html");
    private static final Path TEMPLATE = Path.of("src/main/resources/templates/ai-invoice-reader.html");
    private static final Path JAVASCRIPT = Path.of("src/main/resources/static/js/ai-invoice-reader.js");
    private static final Path SERVICE_WORKER = Path.of("src/main/resources/static/sw.js");

    @Test
    void sidebarExposesAiInvoiceReaderNavigation() throws IOException {
        String sidebar = Files.readString(SIDEBAR);

        assertThat(sidebar).contains(
                "#{menu.aiSection}",
                "@{/ai/invoice-reader}",
                "#{menu.aiInvoiceReader}"
        );
    }

    @Test
    void invoiceReaderPageSupportsLocalInvoiceProcessingResultAndDebugText() throws IOException {
        String template = Files.readString(TEMPLATE);
        String javascript = Files.readString(JAVASCRIPT);

        assertThat(template).contains(
                "id=\"aiInvoiceReaderForm\"",
                "id=\"aiInvoiceDropZone\"",
                "accept=\"application/pdf,image/jpeg,image/png,image/webp\"",
                "id=\"aiInvoicePreview\"",
                "id=\"aiInvoiceProcessingResult\"",
                "id=\"aiInvoiceOcrText\"",
                "readonly"
        );
        assertThat(javascript).contains(
                "new FormData()",
                "formData.append(\"file\", file)",
                "\"application/pdf\"",
                "\"image/jpeg\"",
                "invoice-pdf-preview-frame",
                "\"/api/invoices/process\"",
                "renderProcessingResult",
                "renderOcrText",
                "body.draft.sourceText",
                "aiInvoiceReaderOcrCharacters",
                "Authorization"
        ).doesNotContain("renderItems(items)");
    }

    @Test
    void serviceWorkerCachesAiInvoiceReaderShell() throws IOException {
        String serviceWorker = Files.readString(SERVICE_WORKER);

        assertThat(serviceWorker).contains(
                "\"/ai/invoice-reader\"",
                "\"/js/ai-invoice-reader.js\""
        );
    }
}

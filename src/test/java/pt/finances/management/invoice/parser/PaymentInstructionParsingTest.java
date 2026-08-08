package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.WarningCode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentInstructionParsingTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    @Test
    void multibancoReferenceIsInstructionNotCompletedPaymentOrLineItem() {
        String text = """
                ACME SERVICOS SA
                Fatura FT A/2026
                Data de emissao 05/08/2026
                Total a pagar 54,51
                Pagamento por Multibanco
                Entidade 12345 Referência 123 456 789 Montante 54,51
                ATCUD: XYZ-2026
                """;

        InvoiceExtractionResult result = parser.parse(new ExtractionInput(
                text,
                EvidenceSource.NATIVE_PDF_TEXT,
                List.of(),
                List.of(),
                List.of(),
                new ExtractionMetadata("test", "text/plain", null, null, Map.of(), List.of("TEST_TEXT"), List.of()),
                List.of()
        ));

        assertThat(result.lineItems()).isEmpty();
        assertThat(result.payments()).isEmpty();
        assertThat(result.paymentInstructions()).hasSize(1);
        assertThat(result.amounts().amountPaid()).isNull();
        assertThat(result.warnings()).anyMatch(warning -> warning.code() == WarningCode.PAYMENT_REFERENCE_NOT_CONFIRMED_PAYMENT);
        assertThat(result.warnings()).anyMatch(warning -> warning.code() == WarningCode.NO_RELIABLE_LINE_ITEMS);
    }
}

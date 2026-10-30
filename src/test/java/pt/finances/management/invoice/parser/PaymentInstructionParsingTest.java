package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.WarningCode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentInstructionParsingTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    private InvoiceExtractionResult result;

    @BeforeEach
    void parseMultibancoInvoice() {
        String text = """
                ACME SERVICOS SA
                Fatura FT A/2026
                Data de emissao 05/08/2026
                Total a pagar 54,51
                Pagamento por Multibanco
                Entidade 12345 Referência 123 456 789 Montante 54,51
                ATCUD: XYZ-2026
                """;

        result = parser.parse(new ExtractionInput(
                text,
                EvidenceSource.NATIVE_PDF_TEXT,
                List.of(),
                List.of(),
                List.of(),
                new ExtractionMetadata("test", "text/plain", null, null, Map.of(), List.of("TEST_TEXT"), List.of()),
                List.of()
        ));
    }

    @Test
    void multibancoReferenceIsNotALineItem() {
        assertThat(result.lineItems()).isEmpty();
    }

    @Test
    void multibancoReferenceIsNotACompletedPayment() {
        assertThat(result.payments()).isEmpty();
    }

    @Test
    void multibancoReferenceIsInstructionNotCompletedPaymentOrLineItem() {
        assertThat(result.paymentInstructions()).hasSize(1);
    }

    @Test
    void multibancoReferenceAmountIsNotRecordedAsPaid() {
        assertThat(result.amounts().amountPaid()).isNull();
    }

    @Test
    void warnsThatReferenceIsUnconfirmedPaymentAndNoReliableLineItemsWereFound() {
        assertThat(result.warnings())
                .extracting(ExtractionWarning::code)
                .contains(WarningCode.PAYMENT_REFERENCE_NOT_CONFIRMED_PAYMENT, WarningCode.NO_RELIABLE_LINE_ITEMS);
    }
}

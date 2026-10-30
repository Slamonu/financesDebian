package pt.finances.management.invoice.processing;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.InvoiceExtractionResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;

class InvoiceValidationServiceTest {

    private final InvoiceValidationService service = new InvoiceValidationService();

    @Test
    void autoImportWhenCriticalFieldsAreStrongAndFinancialsReconcile() {
        InvoiceValidationSummary summary = validateWithoutQr(new BigDecimal("125.00"));

        assertThat(summary)
                .returns(AutomationDecision.AUTO_IMPORT, from(InvoiceValidationSummary::decision))
                .returns(false, from(InvoiceValidationSummary::hasCriticalIssues));
    }

    @Test
    void manualReviewWhenSubtotalVatDoesNotMatchTotal() {
        InvoiceValidationSummary summary = validateWithoutQr(new BigDecimal("725.00"));

        assertThat(summary.decision()).isEqualTo(AutomationDecision.MANUAL_REVIEW);
    }

    @Test
    void reportsCriticalIssueWhenSubtotalVatDoesNotMatchTotal() {
        InvoiceValidationSummary summary = validateWithoutQr(new BigDecimal("725.00"));

        assertThat(summary.issues()).anyMatch(issue -> "SUBTOTAL_VAT_TOTAL_MISMATCH".equals(issue.code())
                && issue.severity() == ValidationSeverity.CRITICAL);
    }

    @Test
    void manualReviewWhenQrTotalConflictsWithExtractedTotal() {
        InvoiceValidationSummary summary = validateWithConflictingQrTotal();

        assertThat(summary.decision()).isEqualTo(AutomationDecision.MANUAL_REVIEW);
    }

    @Test
    void reportsCriticalIssueWhenQrTotalConflictsWithExtractedTotal() {
        InvoiceValidationSummary summary = validateWithConflictingQrTotal();

        assertThat(summary.issues()).anyMatch(issue -> "QR_TEXT_TOTAL_CONFLICT".equals(issue.code())
                && issue.severity() == ValidationSeverity.CRITICAL);
    }

    private InvoiceValidationSummary validateWithoutQr(BigDecimal total) {
        InvoiceDraft draft = draft(new BigDecimal("101.63"), new BigDecimal("23.37"), total);

        return validate(draft, FiscalExtractionResult.empty("NOT_FOUND"));
    }

    private InvoiceValidationSummary validateWithConflictingQrTotal() {
        InvoiceDraft draft = draft(new BigDecimal("101.63"), new BigDecimal("23.37"), new BigDecimal("125.00"));
        FiscalExtractionResult fiscal = new FiscalExtractionResult("A:505464942*O:725.00", "DECODED",
                "505464942", null, null, null, null, new BigDecimal("725.00"), null, Map.of(), List.of());

        return validate(draft, fiscal);
    }

    private InvoiceValidationSummary validate(InvoiceDraft draft, FiscalExtractionResult fiscal) {
        return service.validate(draft, emptyExtraction(), fiscal,
                new MerchantIdentity("SACOOR", "505464942", FieldConfidence.HIGH, "VALID_PORTUGUESE_NIF"));
    }

    private InvoiceDraft draft(BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        return new InvoiceDraft(
                high("SACOOR"),
                high("505464942"),
                FieldValue.empty(),
                FieldValue.empty(),
                high("FT 2025A350/4943"),
                FieldValue.empty(),
                high("2025-08-30"),
                FieldValue.empty(),
                high("EUR"),
                highMoney(subtotal),
                highMoney(vat),
                highMoney(total),
                highMoney(total),
                high("CARD"),
                List.of(),
                "raw text",
                "OCR",
                "GENERIC",
                "DISABLED",
                List.of("HIGH_CONTRAST+CROPPED"),
                Map.of()
        );
    }

    private FieldValue<String> high(String value) {
        return new FieldValue<>(value, FieldConfidence.HIGH, List.of(), List.of(), List.of());
    }

    private FieldValue<BigDecimal> highMoney(BigDecimal value) {
        return new FieldValue<>(value, FieldConfidence.HIGH, List.of(), List.of(), List.of());
    }

    private InvoiceExtractionResult emptyExtraction() {
        return new InvoiceExtractionResult("v1", null, null, null, null, List.of(), List.of(), List.of(),
                List.of(), List.of(), null, null, List.of(), null, null, null, null, List.of(), null,
                List.of(), null, null, null, null, null, null, "raw text");
    }
}

package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.ConfidenceSummary;
import pt.finances.management.invoice.model.DocumentData;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.FiscalData;
import pt.finances.management.invoice.model.PartyData;
import pt.finances.management.invoice.model.ValidationResult;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConfidenceEngineTest {

    private final ConfidenceEngine confidenceEngine = new ConfidenceEngine();

    @Test
    void criticalFieldConfidenceUsesSelectedCandidateQualityInsteadOfPresenceOnly() {
        DocumentData document = new DocumentData("RECEIPT", "FRIURA-001", null, "2026-07-26", null, null, "EUR", "pt-PT");
        PartyData merchant = new PartyData("Noisy Merchant", null, null, 0.9, List.of("row-0001"));
        FiscalData fiscal = new FiscalData(null, null, null, null, null, "NOT_ATTEMPTED", 0.0, List.of());
        Amounts amounts = new Amounts(null, null, null, null, null, new BigDecimal("39.01"), null, null, null);
        ValidationResult validation = new ValidationResult(ArithmeticStatus.NOT_ENOUGH_DATA, List.of(), List.of(), List.of(), List.of(), List.of());

        ConfidenceSummary weak = confidenceEngine.summarize(
                document,
                merchant,
                fiscal,
                amounts,
                List.of(),
                List.of(),
                List.of(),
                validation,
                List.of(),
                List.of(
                        candidate("/merchant/name", "Noisy Merchant", "noisy merchant", 0.35),
                        candidate("/document/number", "FRIURA-001", "FRIURA-001", 0.20),
                        candidate("/document/issueDate", "2026-07-26", "2026-07-26", 0.95),
                        candidate("/document/currency", "EUR", "EUR", 0.80),
                        candidate("/amounts/grossTotal", "39.01", "39.01", 0.95)
                )
        );
        ConfidenceSummary strong = confidenceEngine.summarize(
                document,
                merchant,
                fiscal,
                amounts,
                List.of(),
                List.of(),
                List.of(),
                validation,
                List.of(),
                List.of(
                        candidate("/merchant/name", "Noisy Merchant", "noisy merchant", 0.95),
                        candidate("/document/number", "FRIURA-001", "FRIURA-001", 0.95),
                        candidate("/document/issueDate", "2026-07-26", "2026-07-26", 0.95),
                        candidate("/document/currency", "EUR", "EUR", 0.95),
                        candidate("/amounts/grossTotal", "39.01", "39.01", 0.95)
                )
        );

        assertThat(weak.criticalFields().confidence()).isLessThan(strong.criticalFields().confidence());
        assertThat(weak.criticalFields().confidence()).isLessThan(0.75);
        assertThat(weak.criticalFields().reasons())
                .contains("MERCHANT_OR_ISSUER_CANDIDATE_QUALITY", "DOCUMENT_NUMBER_CANDIDATE_QUALITY");
    }

    @Test
    void presentFieldsWithoutSelectedCandidatesUseLimitedFallbackConfidence() {
        DocumentData document = new DocumentData("RECEIPT", "FRIURA-001", null, "2026-07-26", null, null, "EUR", "pt-PT");
        PartyData merchant = new PartyData("Noisy Merchant", null, null, 0.9, List.of("row-0001"));
        FiscalData fiscal = new FiscalData(null, null, null, null, null, "NOT_ATTEMPTED", 0.0, List.of());
        Amounts amounts = new Amounts(null, null, null, null, null, new BigDecimal("39.01"), null, null, null);
        ValidationResult validation = new ValidationResult(ArithmeticStatus.NOT_ENOUGH_DATA, List.of(), List.of(), List.of(), List.of(), List.of());

        ConfidenceSummary summary = confidenceEngine.summarize(
                document,
                merchant,
                fiscal,
                amounts,
                List.of(),
                List.of(),
                List.of(),
                validation,
                List.of(),
                List.of()
        );

        assertThat(summary.criticalFields().confidence()).isLessThan(0.5);
        assertThat(summary.criticalFields().reasons())
                .contains("DOCUMENT_NUMBER_PRESENT_WITHOUT_CANDIDATE_QUALITY", "GROSS_TOTAL_PRESENT_WITHOUT_CANDIDATE_QUALITY");
    }

    private CandidateValue candidate(String path, String value, String normalizedValue, double confidence) {
        return new CandidateValue(
                path,
                value,
                normalizedValue,
                EvidenceSource.OCR,
                List.of("row-0001"),
                confidence,
                List.of("TEST_CANDIDATE"),
                "ocr-test"
        );
    }
}

package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.ReviewState;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.model.WarningSeverity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceExtractionParserSemanticTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void extractsFuelReceiptWithoutTurningPaymentTaxOrFiscalRowsIntoItems() throws Exception {
        Path fixture = Path.of("src/test/resources/receipt-fixtures/synthetic-fuel-receipt-001");
        String text = Files.readString(fixture.resolve("source.txt"));
        JsonNode expectations = objectMapper.readTree(Files.readString(fixture.resolve("expectations.json")));

        InvoiceExtractionResult result = parser.parse(new ExtractionInput(
                text,
                EvidenceSource.NATIVE_PDF_TEXT,
                List.of(),
                List.of(),
                List.of(),
                new ExtractionMetadata("test", "text/plain", null, null, Map.of(), List.of("TEST_TEXT"), List.of()),
                List.of()
        ));

        assertThat(result.document().issueDate()).isEqualTo(expectations.get("required").get("/document/issueDate").asString());
        assertThat(result.amounts().grossTotal().toString()).isEqualTo(expectations.get("required").get("/amounts/grossTotal").asString());
        assertThat(result.amounts().taxTotal().toString()).isEqualTo(expectations.get("required").get("/amounts/taxTotal").asString());
        assertThat(result.lineItems()).hasSizeBetween(
                expectations.get("minimumLineItemCount").asInt(),
                expectations.get("maximumLineItemCount").asInt()
        );

        String joinedItemNames = result.lineItems()
                .stream()
                .map(item -> TextNormalizer.normalize(item.name()))
                .reduce("", (left, right) -> left + " " + right);
        expectations.get("forbiddenItemTerms").forEach(term ->
                assertThat(joinedItemNames).doesNotContain(TextNormalizer.normalize(term.asString()))
        );
        assertThat(result.payments()).hasSize(1);
        assertThat(result.paymentInstructions()).isEmpty();
        assertThat(result.fiscal().atcud()).isEqualTo("ABCD1234-12345");
        assertThat(result.fiscal().softwareCertificateNumber()).isEqualTo("9999");
        assertThat(result.warnings()).noneMatch(warning -> warning.code() == WarningCode.NO_RELIABLE_LINE_ITEMS);
        assertThat(result.validation().failedRules()).isEmpty();
    }

    @Test
    void extractsNoisyPortugueseFuelReceiptSemanticsConservatively() throws Exception {
        Path fixture = Path.of("src/test/resources/receipt-fixtures/noisy-portuguese-fuel-receipt-001");
        String text = Files.readString(fixture.resolve("source.txt"));

        InvoiceExtractionResult result = parser.parse(new ExtractionInput(
                text,
                EvidenceSource.OCR,
                List.of(),
                List.of(),
                List.of(),
                new ExtractionMetadata("test", "text/plain", "por+eng", "por+eng", Map.of(), List.of("TEST_TEXT"), List.of()),
                List.of()
        ));

        Map<String, RowClassification> classifications = result.evidence().rowClassifications()
                .stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));
        Map<String, ReconstructedRow> rows = result.evidence().rows()
                .stream()
                .collect(Collectors.toMap(ReconstructedRow::id, Function.identity()));

        assertThat(classifications.get("row-0011").role()).isEqualTo(RowRole.ITEM);
        assertThat(classifications.get("row-0012").role()).isEqualTo(RowRole.DISCOUNT);
        assertThat(classifications.get("row-0018").role()).isEqualTo(RowRole.TOTAL);
        assertThat(classifications.get("row-0019").role()).isEqualTo(RowRole.PAYMENT);
        assertThat(classifications.get("row-0033").role()).isEqualTo(RowRole.LEGAL_FOOTER);
        assertThat(classifications.get("row-0034").role()).isEqualTo(RowRole.LEGAL_FOOTER);

        assertThat(result.lineItems()).isNotEmpty();
        assertThat(result.adjustments()).isNotEmpty();
        assertThat(result.payments()).isNotEmpty();
        assertThat(result.paymentInstructions()).isEmpty();
        assertThat(result.document().issueDate()).isEqualTo("2026-07-26");
        assertThat(result.document().currency()).isEqualTo("EUR");
        assertThat(result.amounts().grossTotal().toString()).isEqualTo("39.01");
        assertThat(result.amounts().amountPaid().toString()).isEqualTo("39.01");
        assertThat(result.fiscal().issuerNif()).isNull();
        assertThat(result.review().state()).isEqualTo(ReviewState.NEEDS_REVIEW);

        assertThat(result.lineItems()).anySatisfy(item -> {
            assertThat(item.evidenceIds()).contains("row-0011");
            assertThat(TextNormalizer.normalize(item.name())).contains("gasolinrg");
            assertThat(item.type()).isEqualTo("FUEL");
            assertThat(item.rawDescription()).isEqualTo("GASOLINRG");
            assertThat(item.displayName()).isEqualTo("Gasolina");
            assertThat(item.semanticProductType()).isEqualTo("GASOLINE");
            assertThat(item.quantity()).isNull();
            assertThat(item.unitPrice()).isNull();
            assertThat(item.grossAmount()).isNull();
            assertThat(item.printedLineTotal()).isNull();
            assertThat(item.preDiscountAmount()).isNull();
            assertThat(item.discountAmount()).isNull();
            assertThat(item.finalAmount()).isNull();
        });
        assertThat(result.adjustments()).anySatisfy(adjustment -> {
            assertThat(adjustment.type()).isEqualTo("DISCOUNT");
            assertThat(adjustment.evidenceIds()).contains("row-0012");
            assertThat(adjustment.amount()).isNull();
            assertThat(adjustment.appliesToLineItemId()).isNull();
        });
        assertThat(result.payments()).anySatisfy(payment -> {
            assertThat(payment.type()).isEqualTo("CARD");
            assertThat(payment.status()).isEqualTo("COMPLETED");
            assertThat(payment.amount().toString()).isEqualTo("39.01");
            assertThat(payment.evidenceIds()).contains("row-0019");
        });

        assertThat(rows.get("row-0033").rawText()).contains("entidades");
        assertThat(result.paymentInstructions()).noneMatch(instruction -> instruction.evidenceIds().contains("row-0033"));
        assertThat(result.paymentInstructions()).noneMatch(instruction -> instruction.evidenceIds().contains("row-0034"));

        assertThat(result.lineItems()).noneMatch(item -> item.evidenceIds().contains("row-0018"));
        assertThat(result.lineItems()).noneMatch(item -> item.evidenceIds().contains("row-0019"));
        assertThat(result.lineItems()).noneMatch(item -> item.evidenceIds().stream().anyMatch(id -> {
            String normalized = TextNormalizer.normalize(rows.get(id).rawText());
            return normalized.contains("iva")
                    || normalized.contains("isp")
                    || normalized.contains("co2")
                    || normalized.contains("energia")
                    || normalized.contains("gasoleas")
                    || normalized.contains("autucas");
        }));

        assertThat(result.validation().arithmeticStatus()).isEqualTo(ArithmeticStatus.PARTIAL);
        assertThat(statusFor(result, "LINE_TOTALS_RECONCILE_TO_GROSS")).isEqualTo(ReconciliationCheckStatus.NOT_ENOUGH_DATA);
        assertThat(statusFor(result, "PAYMENT_RECONCILES_TO_GROSS")).isEqualTo(ReconciliationCheckStatus.PASSED);
        assertThat(result.validation().failedRules()).doesNotContain("LINE_TOTALS_RECONCILE_TO_GROSS");
        assertThat(result.validation().passedRules()).contains("COMPLETED_PAYMENTS_EQUAL_AMOUNT_PAID", "PAYMENT_RECONCILES_TO_GROSS");
        assertThat(result.warnings()).noneMatch(warning ->
                warning.code() == WarningCode.TOTALS_DO_NOT_RECONCILE
                        && warning.severity() == WarningSeverity.SEVERE
        );
        assertThat(result.warnings()).anyMatch(warning ->
                warning.code() == WarningCode.TOTALS_NOT_FULLY_RECONCILABLE
                        && warning.severity() == WarningSeverity.WARNING
        );
    }

    private ReconciliationCheckStatus statusFor(InvoiceExtractionResult result, String code) {
        return result.validation().checks()
                .stream()
                .filter(check -> code.equals(check.code()))
                .findFirst()
                .orElseThrow()
                .status();
    }
}

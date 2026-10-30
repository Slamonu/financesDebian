package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.Payment;
import pt.finances.management.invoice.model.PaymentInstruction;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.ReviewState;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.model.WarningSeverity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class InvoiceExtractionParserSemanticTest {

    private static final Path FIXTURES = Path.of("src/test/resources/receipt-fixtures");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    enum Receipt {
        SYNTHETIC_FUEL("synthetic-fuel-receipt-001", EvidenceSource.NATIVE_PDF_TEXT, null),
        NOISY_PORTUGUESE_FUEL("noisy-portuguese-fuel-receipt-001", EvidenceSource.OCR, "por+eng");

        private final String directory;
        private final EvidenceSource source;
        private final String ocrLanguages;

        Receipt(String directory, EvidenceSource source, String ocrLanguages) {
            this.directory = directory;
            this.source = source;
            this.ocrLanguages = ocrLanguages;
        }

        Path file(String name) {
            return FIXTURES.resolve(directory).resolve(name);
        }

        ExtractionInput input() throws IOException {
            return new ExtractionInput(
                    Files.readString(file("source.txt")),
                    source,
                    List.of(),
                    List.of(),
                    List.of(),
                    new ExtractionMetadata("test", "text/plain", ocrLanguages, ocrLanguages, Map.of(), List.of("TEST_TEXT"), List.of()),
                    List.of()
            );
        }
    }

    @ParameterizedTest(name = "{0}: {1} = {2}")
    @MethodSource({"syntheticFuelReceiptFields", "noisyPortugueseFuelReceiptFields"})
    void extractsExpectedFieldValue(Receipt receipt, Function<InvoiceExtractionResult, ?> field, Object expected) throws IOException {
        InvoiceExtractionResult result = parse(receipt);

        assertThat(field.apply(result)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(Receipt.class)
    void doesNotInventPaymentInstructions(Receipt receipt) throws IOException {
        InvoiceExtractionResult result = parse(receipt);

        assertThat(result.paymentInstructions()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("forbiddenItemTerms")
    void extractsFuelReceiptWithoutTurningPaymentTaxOrFiscalRowsIntoItems(String forbiddenTerm) throws IOException {
        InvoiceExtractionResult result = parse(Receipt.SYNTHETIC_FUEL);

        assertThat(joinedItemNames(result)).doesNotContain(TextNormalizer.normalize(forbiddenTerm));
    }

    @Test
    void syntheticFuelReceiptLineItemCountMatchesExpectations() throws IOException {
        JsonNode expectations = syntheticExpectations();
        InvoiceExtractionResult result = parse(Receipt.SYNTHETIC_FUEL);

        assertThat(result.lineItems()).hasSizeBetween(
                expectations.get("minimumLineItemCount").asInt(),
                expectations.get("maximumLineItemCount").asInt()
        );
    }

    @Test
    void syntheticFuelReceiptExtractsExactlyOnePayment() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.SYNTHETIC_FUEL);

        assertThat(result.payments()).hasSize(1);
    }

    @Test
    void syntheticFuelReceiptDoesNotWarnAboutUnreliableLineItems() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.SYNTHETIC_FUEL);

        assertThat(result.warnings())
                .extracting(ExtractionWarning::code)
                .doesNotContain(WarningCode.NO_RELIABLE_LINE_ITEMS);
    }

    @Test
    void syntheticFuelReceiptFailsNoValidationRules() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.SYNTHETIC_FUEL);

        assertThat(result.validation().failedRules()).isEmpty();
    }

    @ParameterizedTest(name = "{0} is classified as {1}")
    @CsvSource({
            "row-0011, ITEM",
            "row-0012, DISCOUNT",
            "row-0018, TOTAL",
            "row-0019, PAYMENT",
            "row-0033, LEGAL_FOOTER",
            "row-0034, LEGAL_FOOTER"
    })
    void classifiesNoisyPortugueseFuelReceiptRows(String rowId, RowRole expectedRole) throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(rowClassifications(result).get(rowId).role()).isEqualTo(expectedRole);
    }

    @Test
    void noisyReceiptFuelRowBecomesLineItem() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.lineItems())
                .isNotEmpty()
                .flatExtracting(LineItem::evidenceIds)
                .contains("row-0011");
    }

    @Test
    void noisyReceiptDiscountRowBecomesAdjustment() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.adjustments())
                .isNotEmpty()
                .flatExtracting(Adjustment::evidenceIds)
                .contains("row-0012");
    }

    @Test
    void noisyReceiptPaymentRowBecomesPayment() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.payments())
                .isNotEmpty()
                .flatExtracting(Payment::evidenceIds)
                .contains("row-0019");
    }

    @Test
    void noisyReceiptFuelItemKeepsOcrSpellingInItsName() throws IOException {
        LineItem fuelItem = fuelItem(parse(Receipt.NOISY_PORTUGUESE_FUEL));

        assertThat(TextNormalizer.normalize(fuelItem.name())).contains("gasolinrg");
    }

    @Test
    void extractsNoisyPortugueseFuelReceiptSemanticsConservatively() throws IOException {
        LineItem fuelItem = fuelItem(parse(Receipt.NOISY_PORTUGUESE_FUEL));

        assertThat(fuelItem)
                .extracting(
                        LineItem::quantity,
                        LineItem::unitPrice,
                        LineItem::grossAmount,
                        LineItem::printedLineTotal,
                        LineItem::preDiscountAmount,
                        LineItem::discountAmount,
                        LineItem::finalAmount
                )
                .containsOnlyNulls();
    }

    @Test
    void noisyReceiptDiscountIsNotGivenAnUnreadAmountOrTargetLineItem() throws IOException {
        Adjustment discount = discountAdjustment(parse(Receipt.NOISY_PORTUGUESE_FUEL));

        assertThat(discount)
                .extracting(Adjustment::amount, Adjustment::appliesToLineItemId)
                .containsOnlyNulls();
    }

    @Test
    void noisyReceiptLegalFooterRowKeepsEntityText() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(rows(result).get("row-0033").rawText()).contains("entidades");
    }

    @ParameterizedTest
    @ValueSource(strings = {"row-0033", "row-0034"})
    void noisyReceiptLegalFooterRowsDoNotBecomePaymentInstructions(String rowId) throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.paymentInstructions())
                .flatExtracting(PaymentInstruction::evidenceIds)
                .doesNotContain(rowId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"row-0018", "row-0019"})
    void noisyReceiptTotalAndPaymentRowsDoNotBecomeLineItems(String rowId) throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.lineItems())
                .flatExtracting(LineItem::evidenceIds)
                .doesNotContain(rowId);
    }

    @Test
    void noisyReceiptTaxEnergyAndLegalRowsDoNotBecomeLineItems() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);
        Map<String, ReconstructedRow> rows = rows(result);

        assertThat(result.lineItems()).noneMatch(item -> item.evidenceIds().stream().anyMatch(id -> {
            String normalized = TextNormalizer.normalize(rows.get(id).rawText());
            return normalized.contains("iva")
                    || normalized.contains("isp")
                    || normalized.contains("co2")
                    || normalized.contains("energia")
                    || normalized.contains("gasoleas")
                    || normalized.contains("autucas");
        }));
    }

    @Test
    void noisyReceiptDoesNotFailLineTotalsRuleWithoutLineAmounts() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.validation().failedRules()).doesNotContain("LINE_TOTALS_RECONCILE_TO_GROSS");
    }

    @Test
    void noisyReceiptPassesPaymentReconciliationRules() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.validation().passedRules()).contains("COMPLETED_PAYMENTS_EQUAL_AMOUNT_PAID", "PAYMENT_RECONCILES_TO_GROSS");
    }

    @Test
    void noisyReceiptDoesNotRaiseSevereTotalsMismatchWarning() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.warnings())
                .extracting(ExtractionWarning::code, ExtractionWarning::severity)
                .doesNotContain(tuple(WarningCode.TOTALS_DO_NOT_RECONCILE, WarningSeverity.SEVERE));
    }

    @Test
    void noisyReceiptWarnsThatTotalsAreNotFullyReconcilable() throws IOException {
        InvoiceExtractionResult result = parse(Receipt.NOISY_PORTUGUESE_FUEL);

        assertThat(result.warnings())
                .extracting(ExtractionWarning::code, ExtractionWarning::severity)
                .contains(tuple(WarningCode.TOTALS_NOT_FULLY_RECONCILABLE, WarningSeverity.WARNING));
    }

    static Stream<Arguments> syntheticFuelReceiptFields() throws IOException {
        JsonNode required = syntheticExpectations().get("required");
        Receipt receipt = Receipt.SYNTHETIC_FUEL;

        return Stream.of(
                field(receipt, "/document/issueDate", result -> result.document().issueDate(),
                        required.get("/document/issueDate").asString()),
                field(receipt, "/amounts/grossTotal", result -> result.amounts().grossTotal().toString(),
                        required.get("/amounts/grossTotal").asString()),
                field(receipt, "/amounts/taxTotal", result -> result.amounts().taxTotal().toString(),
                        required.get("/amounts/taxTotal").asString()),
                field(receipt, "/fiscal/atcud", result -> result.fiscal().atcud(), "ABCD1234-12345"),
                field(receipt, "/fiscal/softwareCertificateNumber", result -> result.fiscal().softwareCertificateNumber(), "9999")
        );
    }

    static Stream<Arguments> noisyPortugueseFuelReceiptFields() {
        Receipt receipt = Receipt.NOISY_PORTUGUESE_FUEL;

        return Stream.of(
                field(receipt, "/document/issueDate", result -> result.document().issueDate(), "2026-07-26"),
                field(receipt, "/document/currency", result -> result.document().currency(), "EUR"),
                field(receipt, "/amounts/grossTotal", result -> result.amounts().grossTotal().toString(), "39.01"),
                field(receipt, "/amounts/amountPaid", result -> result.amounts().amountPaid().toString(), "39.01"),
                field(receipt, "/fiscal/issuerNif", result -> result.fiscal().issuerNif(), null),
                field(receipt, "/review/state", result -> result.review().state(), ReviewState.NEEDS_REVIEW),
                field(receipt, "/validation/arithmeticStatus", result -> result.validation().arithmeticStatus(), ArithmeticStatus.PARTIAL),
                field(receipt, "LINE_TOTALS_RECONCILE_TO_GROSS check",
                        result -> statusFor(result, "LINE_TOTALS_RECONCILE_TO_GROSS"), ReconciliationCheckStatus.NOT_ENOUGH_DATA),
                field(receipt, "PAYMENT_RECONCILES_TO_GROSS check",
                        result -> statusFor(result, "PAYMENT_RECONCILES_TO_GROSS"), ReconciliationCheckStatus.PASSED),
                field(receipt, "fuel item type", result -> fuelItem(result).type(), "FUEL"),
                field(receipt, "fuel item rawDescription", result -> fuelItem(result).rawDescription(), "GASOLINRG"),
                field(receipt, "fuel item displayName", result -> fuelItem(result).displayName(), "Gasolina"),
                field(receipt, "fuel item semanticProductType", result -> fuelItem(result).semanticProductType(), "GASOLINE"),
                field(receipt, "discount adjustment type", result -> discountAdjustment(result).type(), "DISCOUNT"),
                field(receipt, "card payment type", result -> cardPayment(result).type(), "CARD"),
                field(receipt, "card payment status", result -> cardPayment(result).status(), "COMPLETED"),
                field(receipt, "card payment amount", result -> cardPayment(result).amount().toString(), "39.01")
        );
    }

    static Stream<String> forbiddenItemTerms() throws IOException {
        return syntheticExpectations().get("forbiddenItemTerms").valueStream().map(JsonNode::asString);
    }

    private static Arguments field(Receipt receipt,
                                   String description,
                                   Function<InvoiceExtractionResult, ?> reader,
                                   Object expected) {
        return Arguments.of(receipt, Named.of(description, reader), expected);
    }

    private InvoiceExtractionResult parse(Receipt receipt) throws IOException {
        return parser.parse(receipt.input());
    }

    private static JsonNode syntheticExpectations() throws IOException {
        return OBJECT_MAPPER.readTree(Files.readString(Receipt.SYNTHETIC_FUEL.file("expectations.json")));
    }

    private static String joinedItemNames(InvoiceExtractionResult result) {
        return result.lineItems()
                .stream()
                .map(item -> TextNormalizer.normalize(item.name()))
                .reduce("", (left, right) -> left + " " + right);
    }

    private static Map<String, RowClassification> rowClassifications(InvoiceExtractionResult result) {
        return result.evidence().rowClassifications()
                .stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));
    }

    private static Map<String, ReconstructedRow> rows(InvoiceExtractionResult result) {
        return result.evidence().rows()
                .stream()
                .collect(Collectors.toMap(ReconstructedRow::id, Function.identity()));
    }

    private static LineItem fuelItem(InvoiceExtractionResult result) {
        return evidencedBy(result.lineItems(), LineItem::evidenceIds, "row-0011");
    }

    private static Adjustment discountAdjustment(InvoiceExtractionResult result) {
        return evidencedBy(result.adjustments(), Adjustment::evidenceIds, "row-0012");
    }

    private static Payment cardPayment(InvoiceExtractionResult result) {
        return evidencedBy(result.payments(), Payment::evidenceIds, "row-0019");
    }

    private static <T> T evidencedBy(List<T> entries, Function<T, List<String>> evidenceIds, String rowId) {
        return entries.stream()
                .filter(entry -> evidenceIds.apply(entry).contains(rowId))
                .findFirst()
                .orElseThrow();
    }

    private static ReconciliationCheckStatus statusFor(InvoiceExtractionResult result, String code) {
        return result.validation().checks()
                .stream()
                .filter(check -> code.equals(check.code()))
                .findFirst()
                .orElseThrow()
                .status();
    }
}

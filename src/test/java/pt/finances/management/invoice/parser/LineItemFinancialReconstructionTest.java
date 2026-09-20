package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionMetadata;
import pt.finances.management.invoice.model.FieldSuggestion;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.PageEvidence;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReviewFieldState;
import pt.finances.management.invoice.model.ReviewedFieldValue;
import pt.finances.management.invoice.model.SuggestionSource;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.model.ValidationResult;
import pt.finances.management.invoice.model.VisualLine;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;
import pt.finances.management.invoice.ocr.RegionPurpose;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LineItemFinancialReconstructionTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    @Test
    void reconstructsFullySupportedSingleFuelItemWithImmediateDiscount() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "UN", 0.30), token("h3", "QTD", 0.42), token("h4", "P.UNIT", 0.58), token("h5", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20), token("d3", "0,99", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78)),
                line("payment", 5, 0.60, token("p1", "CARTAO", 0.05), token("p2", "BANCARIO", 0.20), token("p3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        Adjustment adjustment = result.adjustments().getFirst();

        assertThat(item.rawDescription()).isEqualTo("GASOLINA");
        assertThat(item.displayName()).isEqualTo("Gasolina");
        assertThat(item.semanticProductType()).isEqualTo("GASOLINE");
        assertThat(item.quantity()).isEqualByComparingTo("19.81");
        assertThat(item.unit()).isEqualTo("L");
        assertThat(item.unitPrice()).isEqualByComparingTo("2.019");
        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(item.discountAmount()).isEqualByComparingTo("0.99");
        assertThat(item.finalAmount()).isEqualByComparingTo("39.01");
        assertThat(item.printedLineTotal()).isEqualByComparingTo("40.00");
        assertThat(item.grossAmount()).isEqualByComparingTo("39.01");
        assertThat(adjustment.amount()).isEqualByComparingTo("0.99");
        assertThat(adjustment.appliesToLineItemId()).isEqualTo(item.id());
        assertThat(adjustment.amountSource()).isEqualTo(EvidenceSource.OCR);
        assertThat(statusFor(result, "LINE_QUANTITY_UNIT_PRICE_TOTAL")).isEqualTo(ReconciliationCheckStatus.PASSED);
        assertThat(statusFor(result, "LINE_TOTALS_RECONCILE_TO_GROSS")).isEqualTo(ReconciliationCheckStatus.PASSED);
        assertThat(candidate(result, "/lineItems/item-0001/preDiscountAmount", "40.00").reasons())
                .contains("QUANTITY_UNIT_PRICE_RECONCILES", "ITEM_AMOUNT_COLUMN");
        assertThat(candidate(result, "/adjustments/adjustment-0001/amount", "0.99").reasons())
                .contains("DISCOUNT_AMOUNT_COLUMN", "LINE_TOTAL_MINUS_DISCOUNT_RECONCILES");
    }

    @Test
    void doesNotUseOnePhysicalTokenForQuantityUnitPriceAndAmountArithmetic() {
        InvoiceExtractionResult result = parser.parse(inputWithAttempts(List.of(
                targetedItemRowAttempt("roi-p01-0001", "1", List.of("row-0001"),
                        new TextToken("roi-t1", 1, "1", 0.78, 0.25, 0.02, 0.02, 0.95, EvidenceSource.OCR))
        ),
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();

        assertThat(item.quantity()).isNull();
        assertThat(item.unitPrice()).isNull();
        assertThat(item.preDiscountAmount()).isNull();
        assertThat(item.printedLineTotal()).isNull();
        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> candidate.reasons().contains("QUANTITY_UNIT_PRICE_RECONCILES"));
    }

    @Test
    void arithmeticBonusRequiresDistinctCorrectlyPositionedCandidates() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "UN", 0.30), token("h3", "QTD", 0.42), token("h4", "P.UNIT", 0.58), token("h5", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "40,00", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        CandidateValue rawAmount = result.evidence().candidates()
                .stream()
                .filter(candidate -> "/lineItems/item-0001/preDiscountAmount".equals(candidate.fieldPath()))
                .filter(candidate -> "40.00".equals(candidate.normalizedValue()))
                .filter(candidate -> !candidate.reasons().contains("QUANTITY_UNIT_PRICE_RECONCILES"))
                .findFirst()
                .orElseThrow();
        CandidateValue selectedAmount = candidate(result, "/lineItems/item-0001/preDiscountAmount", "40.00");

        assertThat(item.quantity()).isEqualByComparingTo("19.81");
        assertThat(item.unitPrice()).isEqualByComparingTo("2.019");
        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(rawAmount.evidenceIds()).contains("i5");
        assertThat(selectedAmount.confidence()).isGreaterThan(rawAmount.confidence());
        assertThat(selectedAmount.reasons()).contains("QUANTITY_UNIT_PRICE_RECONCILES");
    }

    @Test
    void singleItemDiscountContradictionRejectsPreDiscountBelowDocumentTotal() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "1,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();

        assertThat(result.adjustments()).hasSize(1);
        assertThat(item.preDiscountAmount()).isNull();
        assertThat(item.printedLineTotal()).isNull();
        assertThat(result.evidence().candidates())
                .anyMatch(candidate -> "/lineItems/item-0001/preDiscountAmount".equals(candidate.fieldPath())
                        && "1.00".equals(candidate.normalizedValue())
                        && candidate.reasons().contains("ITEM_AMOUNT_COLUMN"));
        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/lineItems/item-0001/preDiscountAmount".equals(candidate.fieldPath())
                        && "1.00".equals(candidate.normalizedValue())
                        && candidate.evidenceFamilyKey().startsWith("SELECTED:"));
    }

    @Test
    void discountCandidateThatContradictsSupportedSingleItemEquationIsNotSelected() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "0,94", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        Adjustment adjustment = result.adjustments().getFirst();
        LineItem item = result.lineItems().getFirst();

        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(adjustment.amount()).isEqualByComparingTo("0.99");
        assertThat(adjustment.amountSource()).isEqualTo(EvidenceSource.DERIVED);
        assertThat(result.evidence().candidates())
                .anyMatch(candidate -> "/adjustments/adjustment-0001/amount".equals(candidate.fieldPath())
                        && "0.94".equals(candidate.normalizedValue())
                        && candidate.reasons().contains("DISCOUNT_AMOUNT_COLUMN"));
        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/adjustments/adjustment-0001/amount".equals(candidate.fieldPath())
                        && "0.94".equals(candidate.normalizedValue())
                        && candidate.evidenceFamilyKey().startsWith("SELECTED:"));
    }

    @Test
    void derivesMissingDiscountOnlyWhenSingleItemStructureIsUnambiguous() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        Adjustment adjustment = result.adjustments().getFirst();

        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(item.discountAmount()).isEqualByComparingTo("0.99");
        assertThat(item.finalAmount()).isEqualByComparingTo("39.01");
        assertThat(adjustment.amount()).isEqualByComparingTo("0.99");
        assertThat(adjustment.amountSource()).isEqualTo(EvidenceSource.DERIVED);
        assertThat(candidate(result, "/adjustments/adjustment-0001/amount", "0.99").reasons())
                .contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_TOTAL")
                .doesNotContain("OCR_NUMERIC_VALUE");
    }

    @Test
    void doesNotInventBothLineAmountAndDiscountFromTotalAlone() {
        InvoiceExtractionResult result = parser.parse(input(
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        Adjustment adjustment = result.adjustments().getFirst();

        assertThat(item.preDiscountAmount()).isNull();
        assertThat(item.discountAmount()).isNull();
        assertThat(item.finalAmount()).isNull();
        assertThat(adjustment.amount()).isNull();
        assertThat(candidate(result, "/lineItems/item-0001/unitPrice", "2.019").reasons())
                .contains("IMPLIED_UNIT_PRICE_DECIMAL", "UNIT_PRICE_DECIMAL_SHAPE");
    }

    @Test
    void candidateBelowCanonicalThresholdCanBecomeReviewSuggestion() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "40,00", 0.78, 0.30), token("i8", "@", 0.88)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78)),
                line("payment", 5, 0.60, token("p1", "CARTAO", 0.05), token("p2", "BANCARIO", 0.20), token("p3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();
        FieldSuggestion amountSuggestion = suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00");
        FieldSuggestion discountSuggestion = suggestion(result, "/lineItems/item-0001/discountAmount", "0.99");
        FieldSuggestion finalSuggestion = suggestion(result, "/lineItems/item-0001/finalAmount", "39.01");

        assertThat(item.preDiscountAmount()).isNull();
        assertThat(item.discountAmount()).isNull();
        assertThat(item.finalAmount()).isNull();
        assertThat(amountSuggestion.confidence()).isLessThan(0.80);
        assertThat(amountSuggestion.source()).isEqualTo(SuggestionSource.OCR);
        assertThat(amountSuggestion.reasons())
                .contains("ITEM_AMOUNT_COLUMN", "BELOW_OR_FAILED_CANONICAL_ACCEPTANCE", "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL");
        assertThat(discountSuggestion.source()).isEqualTo(SuggestionSource.DERIVED);
        assertThat(discountSuggestion.reasons()).contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_GROSS_TOTAL");
        assertThat(discountSuggestion.confidence()).isLessThanOrEqualTo(amountSuggestion.confidence());
        assertThat(finalSuggestion.source()).isEqualTo(SuggestionSource.DERIVED);
        assertThat(finalSuggestion.reasons()).contains("DERIVED_FROM_SINGLE_ITEM_DOCUMENT_TOTAL", "PAYMENT_RECONCILES_TO_GROSS");
        assertThat(result.review().fields())
                .anySatisfy(field -> {
                    assertThat(field.path()).isEqualTo("/lineItems/item-0001/preDiscountAmount");
                    assertThat(field.state()).isEqualTo(ReviewFieldState.SUGGESTED);
                });
    }

    @Test
    void targetedOcrCandidateBelowCanonicalThresholdKeepsTargetedProvenanceAsSuggestion() {
        LineItem item = new LineItem(
                "item-0001",
                "FUEL",
                "GASOLINRG",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "fuel",
                0.74,
                List.of("row-0001"),
                null,
                null
        );
        Adjustment adjustment = new Adjustment("adjustment-0001", "DISCOUNT", "DESCONTO", null, 0.88, List.of("row-0002"));
        CandidateValue candidate = new CandidateValue(
                "/lineItems/item-0001/preDiscountAmount",
                "40,00",
                "40.00",
                EvidenceSource.OCR,
                List.of("roi-p01-amount-0001:row-0001", "roi-amount-t1"),
                0.49,
                List.of("OCR_NUMERIC_VALUE", "TARGETED_OCR_REGION", "NUMERIC_CELL_OCR", "SEMANTIC_COLUMN_AMOUNT", "MONEY_AMOUNT_SHAPE"),
                "roi-p01-amount-0001"
        );

        ReviewSuggestionResult result = new ReviewSuggestionService().suggest(
                List.of(item),
                List.of(adjustment),
                new Amounts(null, null, null, null, null, new BigDecimal("39.01"), null, null, null),
                List.of(candidate),
                new ValidationResult(ArithmeticStatus.NOT_ENOUGH_DATA, List.of(), List.of(), List.of(), List.of(), List.of())
        );
        FieldSuggestion amountSuggestion = result.suggestions()
                .stream()
                .filter(suggestion -> "/lineItems/item-0001/preDiscountAmount".equals(suggestion.path()))
                .filter(suggestion -> "40.00".equals(suggestion.normalizedValue()))
                .findFirst()
                .orElseThrow();

        assertThat(amountSuggestion.source()).isEqualTo(SuggestionSource.TARGETED_OCR);
        assertThat(amountSuggestion.confidence()).isLessThan(0.80);
        assertThat(amountSuggestion.evidenceIds()).contains("roi-p01-amount-0001:row-0001", "roi-amount-t1");
        assertThat(amountSuggestion.reasons())
                .contains("TARGETED_OCR_REGION", "NUMERIC_CELL_OCR", "SEMANTIC_COLUMN_AMOUNT", "JOINT_FINANCIAL_SUGGESTION_RANKING", "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL");
    }

    @Test
    void jointlyRanksItemAmountDiscountAndFinalAmountSuggestions() {
        LineItem item = new LineItem(
                "item-0001",
                "FUEL",
                "GASOLINRG",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "fuel",
                0.74,
                List.of("row-0001"),
                null,
                null
        );
        Adjustment adjustment = new Adjustment("adjustment-0001", "DISCOUNT", "DESCONTO", null, 0.88, List.of("row-0002"));
        List<CandidateValue> candidates = List.of(
                new CandidateValue(
                        "/lineItems/item-0001/preDiscountAmount",
                        "49,40",
                        "49.40",
                        EvidenceSource.OCR,
                        List.of("row-0001", "i7"),
                        0.76,
                        List.of("OCR_NUMERIC_VALUE", "ITEM_AMOUNT_COLUMN", "MONEY_AMOUNT_SHAPE"),
                        "ocr-p01-0001"
                ),
                new CandidateValue(
                        "/lineItems/item-0001/preDiscountAmount",
                        "40,00",
                        "40.00",
                        EvidenceSource.OCR,
                        List.of("roi-p01-amount-0001:row-0001", "roi-amount-t1"),
                        0.49,
                        List.of("OCR_NUMERIC_VALUE", "TARGETED_OCR_REGION", "NUMERIC_CELL_OCR", "SEMANTIC_COLUMN_AMOUNT", "MONEY_AMOUNT_SHAPE"),
                        "roi-p01-amount-0001"
                ),
                new CandidateValue(
                        "/adjustments/adjustment-0001/amount",
                        "0,94",
                        "0.94",
                        EvidenceSource.OCR,
                        List.of("roi-p01-discount-0001:row-0001", "roi-discount-t1"),
                        0.72,
                        List.of("OCR_NUMERIC_VALUE", "TARGETED_OCR_REGION", "NUMERIC_CELL_OCR", "SEMANTIC_COLUMN_DISCOUNT_AMOUNT", "DISCOUNT_AMOUNT_COLUMN", "MONEY_AMOUNT_SHAPE"),
                        "roi-p01-discount-0001"
                )
        );

        ReviewSuggestionResult result = new ReviewSuggestionService().suggest(
                List.of(item),
                List.of(adjustment),
                new Amounts(null, null, null, null, null, new BigDecimal("39.01"), null, null, null),
                candidates,
                new ValidationResult(ArithmeticStatus.NOT_ENOUGH_DATA, List.of(), List.of(), List.of(), List.of(), List.of())
        );

        FieldSuggestion amount = firstSuggestion(result, "/lineItems/item-0001/preDiscountAmount");
        FieldSuggestion lineDiscount = firstSuggestion(result, "/lineItems/item-0001/discountAmount");
        FieldSuggestion adjustmentDiscount = firstSuggestion(result, "/adjustments/adjustment-0001/amount");
        FieldSuggestion finalAmount = firstSuggestion(result, "/lineItems/item-0001/finalAmount");

        assertThat(amount.normalizedValue()).isEqualTo("40.00");
        assertThat(amount.source()).isEqualTo(SuggestionSource.TARGETED_OCR);
        assertThat(amount.reasons()).contains("JOINT_FINANCIAL_SUGGESTION_RANKING", "AMOUNT_DISCOUNT_FINAL_RECONCILES");
        assertThat(lineDiscount.normalizedValue()).isEqualTo("0.99");
        assertThat(lineDiscount.source()).isEqualTo(SuggestionSource.DERIVED);
        assertThat(lineDiscount.reasons())
                .contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_GROSS_TOTAL", "DERIVED_DISCOUNT_SUPPORTED_BY_NEARBY_OCR_DISCOUNT_CANDIDATE");
        assertThat(adjustmentDiscount.normalizedValue()).isEqualTo("0.99");
        assertThat(finalAmount.normalizedValue()).isEqualTo("39.01");
        assertThat(result.suggestions())
                .noneMatch(suggestion -> "10.39".equals(suggestion.normalizedValue()));
        assertThat(result.suggestions())
                .anyMatch(suggestion -> "/adjustments/adjustment-0001/amount".equals(suggestion.path())
                        && "0.94".equals(suggestion.normalizedValue()));
    }

    @Test
    void weakGarbageCandidatesDoNotBecomeReviewSuggestions() {
        InvoiceExtractionResult result = parser.parse(inputWithAttempts(List.of(
                targetedItemRowAttempt("roi-p01-0001", "1", List.of("row-0001"),
                        new TextToken("roi-t1", 1, "1", 0.25, 0.02, 0.02, 0.02, 0.95, EvidenceSource.OCR))
        ),
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        assertThat(result.lineItems().getFirst().preDiscountAmount()).isNull();
        assertThat(result.review().suggestions())
                .noneMatch(suggestion -> "1".equals(suggestion.normalizedValue()) || "1.00".equals(suggestion.normalizedValue()));
    }

    @Test
    void contradictoryCandidatesAreNotPresentedAsConfidentSuggestions() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "1,00", 0.78), token("i3", "2,00", 0.58), token("i4", "3,00", 0.42)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        assertThat(result.lineItems().getFirst().preDiscountAmount()).isNull();
        assertThat(result.review().suggestions())
                .noneMatch(suggestion -> "/lineItems/item-0001/preDiscountAmount".equals(suggestion.path())
                        && "1.00".equals(suggestion.normalizedValue()));
    }

    @Test
    void acceptingSuggestionCreatesUserConfirmedReviewDataWithoutMutatingExtraction() {
        InvoiceExtractionResult result = parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "40,00", 0.78, 0.30), token("i8", "@", 0.88)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
        List<CandidateValue> originalEvidence = result.evidence().candidates();
        FieldSuggestion suggestion = suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00");

        ReviewedFieldValue reviewed = suggestion.accept("40.00");

        assertThat(reviewed.state()).isEqualTo(ReviewFieldState.USER_CONFIRMED);
        assertThat(reviewed.source()).isEqualTo(SuggestionSource.USER_CONFIRMED);
        assertThat(reviewed.originalSuggestion()).isEqualTo(suggestion);
        assertThat(reviewed.reasons()).contains("USER_ACCEPTED_REVIEW_SUGGESTION");
        assertThat(result.lineItems().getFirst().preDiscountAmount()).isNull();
        assertThat(result.evidence().candidates()).isEqualTo(originalEvidence);
    }

    @Test
    void doesNotAutomaticallyAttachDiscountInAmbiguousMultiItemDocument() {
        InvoiceExtractionResult result = parser.parse(input(
                line("itemA", 1, 0.25, token("a1", "AGUA", 0.05), token("a2", "1,00", 0.78)),
                line("itemB", 2, 0.30, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.35, token("d1", "DESCONTO", 0.05), token("d2", "0,99", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "40,01", 0.78))
        ));

        assertThat(result.lineItems()).hasSize(2);
        assertThat(result.adjustments()).hasSize(1);
        assertThat(result.adjustments().getFirst().appliesToLineItemId()).isNull();
        assertThat(result.lineItems().get(1).discountAmount()).isNull();
    }

    @Test
    void ispMetadataNumberDoesNotCreateItemQuantityWithoutProductRowSupport() {
        InvoiceExtractionResult result = parser.parse(input(
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("isp", 2, 0.35, token("s1", "ISP", 0.05), token("s2", "0.610E/LT", 0.20), token("s3", "19,81", 0.42), token("s4", "12,08", 0.78)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));

        LineItem item = result.lineItems().getFirst();

        assertThat(item.quantity()).isNull();
        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/lineItems/item-0001/quantity".equals(candidate.fieldPath())
                        && "19.81".equals(candidate.normalizedValue()));
    }

    private CandidateValue candidate(InvoiceExtractionResult result, String fieldPath, String normalizedValue) {
        return result.evidence().candidates()
                .stream()
                .filter(candidate -> fieldPath.equals(candidate.fieldPath()))
                .filter(candidate -> normalizedValue.equals(candidate.normalizedValue()))
                .max(java.util.Comparator.comparingDouble(CandidateValue::confidence))
                .orElseThrow();
    }

    private FieldSuggestion suggestion(InvoiceExtractionResult result, String fieldPath, String normalizedValue) {
        return result.review().suggestions()
                .stream()
                .filter(suggestion -> fieldPath.equals(suggestion.path()))
                .filter(suggestion -> normalizedValue.equals(suggestion.normalizedValue()))
                .findFirst()
                .orElseThrow();
    }

    private FieldSuggestion firstSuggestion(ReviewSuggestionResult result, String fieldPath) {
        return result.suggestions()
                .stream()
                .filter(suggestion -> fieldPath.equals(suggestion.path()))
                .findFirst()
                .orElseThrow();
    }

    private ReconciliationCheckStatus statusFor(InvoiceExtractionResult result, String code) {
        return result.validation().checks()
                .stream()
                .filter(check -> code.equals(check.code()))
                .findFirst()
                .orElseThrow()
                .status();
    }

    private ExtractionInput input(VisualLine... lines) {
        return inputWithAttempts(List.of(), lines);
    }

    private ExtractionInput inputWithAttempts(List<OcrAttemptEvidence> attempts, VisualLine... lines) {
        String rawText = String.join(System.lineSeparator(), List.of(lines).stream().map(VisualLine::text).toList());
        List<TextToken> tokens = new ArrayList<>();
        for (VisualLine line : lines) {
            tokens.addAll(line.tokenIds()
                    .stream()
                    .map(tokenId -> tokenById.get(tokenId))
                    .toList());
        }
        tokenById.clear();
        return new ExtractionInput(
                rawText,
                EvidenceSource.OCR,
                List.of(new PageEvidence(1, 0, 0, EvidenceSource.OCR)),
                tokens,
                List.of(lines),
                "pt-PT",
                new ExtractionMetadata("test", "text/plain", "por+eng", "por+eng", Map.of(), List.of("TEST_TEXT"), List.of()),
                attempts,
                List.of()
        );
    }

    private final Map<String, TextToken> tokenById = new java.util.LinkedHashMap<>();

    private VisualLine line(String id, int index, double y, TextToken... tokens) {
        List<TextToken> tokenList = List.of(tokens);
        tokenList.forEach(token -> tokenById.put(token.id(), token));
        double x = tokenList.stream().mapToDouble(TextToken::x).min().orElse(0.0);
        double right = tokenList.stream().mapToDouble(token -> token.x() + token.width()).max().orElse(1.0);
        String text = tokenList.stream().map(TextToken::text).reduce((left, rightText) -> left + " " + rightText).orElse("");
        return new VisualLine(id, 1, text, x, y, right - x, 0.02, 0.92, EvidenceSource.OCR, tokenList.stream().map(TextToken::id).toList());
    }

    private TextToken token(String id, String text, double x) {
        return token(id, text, x, 0.92);
    }

    private TextToken token(String id, String text, double x, double confidence) {
        return new TextToken(id, 1, text, x, 0.0, Math.max(0.04, text.length() * 0.012), 0.02, confidence, EvidenceSource.OCR);
    }

    private OcrAttemptEvidence targetedItemRowAttempt(String id,
                                                     String text,
                                                     List<String> regionEvidenceIds,
                                                     TextToken... tokens) {
        return targetedAttempt(id, text, regionEvidenceIds, RegionPurpose.ITEM_ROW, "itemRow", false, tokens);
    }

    private OcrAttemptEvidence targetedAttempt(String id,
                                               String text,
                                               List<String> regionEvidenceIds,
                                               RegionPurpose purpose,
                                               String semanticColumn,
                                               boolean numericOnly,
                                               TextToken... tokens) {
        List<TextToken> tokenList = List.of(tokens);
        VisualLine line = new VisualLine(
                "roi-line-0001",
                1,
                text,
                0.72,
                0.25,
                0.08,
                0.02,
                0.95,
                EvidenceSource.OCR,
                tokenList.stream().map(TextToken::id).toList()
        );
        return new OcrAttemptEvidence(
                id,
                1,
                text,
                List.of(new PageEvidence(1, 0, 0, EvidenceSource.OCR)),
                tokenList,
                List.of(line),
                0.95,
                0.95,
                false,
                7,
                List.of("por"),
                "ORIGINAL",
                true,
                10,
                10,
                80,
                24,
                "roi-row-0001",
                purpose,
                semanticColumn,
                regionEvidenceIds,
                numericOnly
        );
    }
}

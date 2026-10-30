package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import pt.finances.management.invoice.model.ReviewField;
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
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.Assertions.tuple;

class LineItemFinancialReconstructionTest {

    private final InvoiceExtractionParser parser = new InvoiceExtractionParser();

    // Fully supported single fuel item with a printed immediate discount.

    @Test
    void reconstructsFullySupportedSingleFuelItemWithImmediateDiscount() {
        LineItem item = parseSupportedFuelItemWithPrintedDiscount().lineItems().getFirst();

        assertThat(item)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns("GASOLINA", from(LineItem::rawDescription))
                .returns("Gasolina", from(LineItem::displayName))
                .returns("GASOLINE", from(LineItem::semanticProductType))
                .returns(new BigDecimal("19.81"), from(LineItem::quantity))
                .returns("L", from(LineItem::unit))
                .returns(new BigDecimal("2.019"), from(LineItem::unitPrice))
                .returns(new BigDecimal("40.00"), from(LineItem::preDiscountAmount))
                .returns(new BigDecimal("0.99"), from(LineItem::discountAmount))
                .returns(new BigDecimal("39.01"), from(LineItem::finalAmount))
                .returns(new BigDecimal("40.00"), from(LineItem::printedLineTotal))
                .returns(new BigDecimal("39.01"), from(LineItem::grossAmount));
    }

    @Test
    void attachesPrintedImmediateDiscountToSupportedFuelItem() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithPrintedDiscount();

        assertThat(result.adjustments().getFirst())
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("0.99"), from(Adjustment::amount))
                .returns(result.lineItems().getFirst().id(), from(Adjustment::appliesToLineItemId))
                .returns(EvidenceSource.OCR, from(Adjustment::amountSource));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"LINE_QUANTITY_UNIT_PRICE_TOTAL", "LINE_TOTALS_RECONCILE_TO_GROSS"})
    void supportedFuelItemPassesLineReconciliationChecks(String checkCode) {
        assertThat(statusFor(parseSupportedFuelItemWithPrintedDiscount(), checkCode))
                .isEqualTo(ReconciliationCheckStatus.PASSED);
    }

    @Test
    void supportedPreDiscountAmountIsBackedByAmountColumnAndQuantityTimesUnitPrice() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithPrintedDiscount();

        assertThat(candidate(result, "/lineItems/item-0001/preDiscountAmount", "40.00").reasons())
                .contains("QUANTITY_UNIT_PRICE_RECONCILES", "ITEM_AMOUNT_COLUMN");
    }

    @Test
    void printedDiscountIsBackedByDiscountColumnAndLineTotalEquation() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithPrintedDiscount();

        assertThat(candidate(result, "/adjustments/adjustment-0001/amount", "0.99").reasons())
                .contains("DISCOUNT_AMOUNT_COLUMN", "LINE_TOTAL_MINUS_DISCOUNT_RECONCILES");
    }

    // One targeted OCR token must not serve as quantity, unit price and amount at once.

    @Test
    void doesNotUseOnePhysicalTokenForQuantityUnitPriceAndAmountArithmetic() {
        LineItem item = parseGarbledFuelRowWithTargetedTokenInAmountColumn().lineItems().getFirst();

        assertThat(item)
                .extracting(LineItem::quantity, LineItem::unitPrice, LineItem::preDiscountAmount, LineItem::printedLineTotal)
                .containsOnlyNulls();
    }

    @Test
    void onePhysicalTokenDoesNotEarnQuantityUnitPriceReconciliation() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithTargetedTokenInAmountColumn();

        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> candidate.reasons().contains("QUANTITY_UNIT_PRICE_RECONCILES"));
    }

    // Arithmetic bonus for distinct, correctly positioned quantity, unit price and amount tokens.

    @Test
    void reconstructsQuantityUnitPriceAndAmountFromDistinctColumns() {
        LineItem item = parseSupportedFuelItemWithoutDiscount().lineItems().getFirst();

        assertThat(item)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("19.81"), from(LineItem::quantity))
                .returns(new BigDecimal("2.019"), from(LineItem::unitPrice))
                .returns(new BigDecimal("40.00"), from(LineItem::preDiscountAmount));
    }

    @Test
    void rawAmountCandidateComesFromAmountColumnToken() {
        CandidateValue rawAmount = rawPreDiscountAmountCandidate(parseSupportedFuelItemWithoutDiscount());

        assertThat(rawAmount.evidenceIds()).contains("i5");
    }

    @Test
    void arithmeticBonusRequiresDistinctCorrectlyPositionedCandidates() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithoutDiscount();
        CandidateValue rawAmount = rawPreDiscountAmountCandidate(result);
        CandidateValue selectedAmount = candidate(result, "/lineItems/item-0001/preDiscountAmount", "40.00");

        assertThat(selectedAmount.confidence()).isGreaterThan(rawAmount.confidence());
    }

    @Test
    void selectedAmountRecordsQuantityUnitPriceReconciliation() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithoutDiscount();

        assertThat(candidate(result, "/lineItems/item-0001/preDiscountAmount", "40.00").reasons())
                .contains("QUANTITY_UNIT_PRICE_RECONCILES");
    }

    // Single item whose only amount is below the document total.

    @Test
    void keepsDiscountRowWhenSingleItemAmountContradictsDocumentTotal() {
        assertThat(parseSingleItemBelowDocumentTotal().adjustments()).hasSize(1);
    }

    @Test
    void singleItemDiscountContradictionRejectsPreDiscountBelowDocumentTotal() {
        LineItem item = parseSingleItemBelowDocumentTotal().lineItems().getFirst();

        assertThat(item)
                .extracting(LineItem::preDiscountAmount, LineItem::printedLineTotal)
                .containsOnlyNulls();
    }

    @Test
    void preDiscountAmountBelowDocumentTotalRemainsAmountColumnCandidate() {
        InvoiceExtractionResult result = parseSingleItemBelowDocumentTotal();

        assertThat(result.evidence().candidates())
                .anyMatch(candidate -> "/lineItems/item-0001/preDiscountAmount".equals(candidate.fieldPath())
                        && "1.00".equals(candidate.normalizedValue())
                        && candidate.reasons().contains("ITEM_AMOUNT_COLUMN"));
    }

    @Test
    void preDiscountAmountBelowDocumentTotalIsNotSelected() {
        InvoiceExtractionResult result = parseSingleItemBelowDocumentTotal();

        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/lineItems/item-0001/preDiscountAmount".equals(candidate.fieldPath())
                        && "1.00".equals(candidate.normalizedValue())
                        && candidate.evidenceFamilyKey().startsWith("SELECTED:"));
    }

    // Printed discount that contradicts a fully supported single item equation.

    @Test
    void keepsSupportedPreDiscountAmountWhenPrintedDiscountContradictsIt() {
        LineItem item = parseSupportedFuelItemWithContradictingPrintedDiscount().lineItems().getFirst();

        assertThat(item.preDiscountAmount()).isEqualByComparingTo("40.00");
    }

    @Test
    void derivesDiscountFromSupportedEquationInsteadOfContradictingPrintedValue() {
        Adjustment adjustment = parseSupportedFuelItemWithContradictingPrintedDiscount().adjustments().getFirst();

        assertThat(adjustment)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("0.99"), from(Adjustment::amount))
                .returns(EvidenceSource.DERIVED, from(Adjustment::amountSource));
    }

    @Test
    void contradictingPrintedDiscountRemainsDiscountColumnCandidate() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithContradictingPrintedDiscount();

        assertThat(result.evidence().candidates())
                .anyMatch(candidate -> "/adjustments/adjustment-0001/amount".equals(candidate.fieldPath())
                        && "0.94".equals(candidate.normalizedValue())
                        && candidate.reasons().contains("DISCOUNT_AMOUNT_COLUMN"));
    }

    @Test
    void discountCandidateThatContradictsSupportedSingleItemEquationIsNotSelected() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithContradictingPrintedDiscount();

        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/adjustments/adjustment-0001/amount".equals(candidate.fieldPath())
                        && "0.94".equals(candidate.normalizedValue())
                        && candidate.evidenceFamilyKey().startsWith("SELECTED:"));
    }

    // Discount row without a printed amount on an unambiguous single item.

    @Test
    void derivesMissingDiscountOnlyWhenSingleItemStructureIsUnambiguous() {
        LineItem item = parseSupportedFuelItemWithUnprintedDiscount().lineItems().getFirst();

        assertThat(item)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("40.00"), from(LineItem::preDiscountAmount))
                .returns(new BigDecimal("0.99"), from(LineItem::discountAmount))
                .returns(new BigDecimal("39.01"), from(LineItem::finalAmount));
    }

    @Test
    void derivedMissingDiscountBecomesDerivedAdjustmentAmount() {
        Adjustment adjustment = parseSupportedFuelItemWithUnprintedDiscount().adjustments().getFirst();

        assertThat(adjustment)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .returns(new BigDecimal("0.99"), from(Adjustment::amount))
                .returns(EvidenceSource.DERIVED, from(Adjustment::amountSource));
    }

    @Test
    void derivedMissingDiscountCandidateIsNotPresentedAsOcrValue() {
        InvoiceExtractionResult result = parseSupportedFuelItemWithUnprintedDiscount();

        assertThat(candidate(result, "/adjustments/adjustment-0001/amount", "0.99").reasons())
                .contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_TOTAL")
                .doesNotContain("OCR_NUMERIC_VALUE");
    }

    // Garbled fuel row: the document total alone must not invent line amount and discount.

    @Test
    void doesNotInventBothLineAmountAndDiscountFromTotalAlone() {
        LineItem item = parseGarbledFuelRowWithUnprintedDiscount().lineItems().getFirst();

        assertThat(item)
                .extracting(LineItem::preDiscountAmount, LineItem::discountAmount, LineItem::finalAmount)
                .containsOnlyNulls();
    }

    @Test
    void doesNotInventDiscountAdjustmentAmountFromTotalAlone() {
        Adjustment adjustment = parseGarbledFuelRowWithUnprintedDiscount().adjustments().getFirst();

        assertThat(adjustment.amount()).isNull();
    }

    @Test
    void infersImpliedUnitPriceDecimalFromGarbledFuelRow() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithUnprintedDiscount();

        assertThat(candidate(result, "/lineItems/item-0001/unitPrice", "2.019").reasons())
                .contains("IMPLIED_UNIT_PRICE_DECIMAL", "UNIT_PRICE_DECIMAL_SHAPE");
    }

    // Low-confidence amount below the canonical threshold becomes a review suggestion.

    @Test
    void belowThresholdCandidateDoesNotMutateCanonicalAmounts() {
        LineItem item = parseGarbledFuelRowWithLowConfidenceAmountAndPayment().lineItems().getFirst();

        assertThat(item)
                .extracting(LineItem::preDiscountAmount, LineItem::discountAmount, LineItem::finalAmount)
                .containsOnlyNulls();
    }

    @Test
    void belowThresholdAmountSuggestionStaysBelowCanonicalConfidence() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();

        assertThat(suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00").confidence()).isLessThan(0.80);
    }

    @ParameterizedTest(name = "{0} = {1} from {2}")
    @CsvSource({
            "/lineItems/item-0001/preDiscountAmount, 40.00, OCR",
            "/lineItems/item-0001/discountAmount, 0.99, DERIVED",
            "/lineItems/item-0001/finalAmount, 39.01, DERIVED"
    })
    void belowThresholdReviewSuggestionsRecordTheirSource(String fieldPath, String normalizedValue, SuggestionSource source) {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();

        assertThat(suggestion(result, fieldPath, normalizedValue).source()).isEqualTo(source);
    }

    @Test
    void candidateBelowCanonicalThresholdCanBecomeReviewSuggestion() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();

        assertThat(suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00").reasons())
                .contains("ITEM_AMOUNT_COLUMN", "BELOW_OR_FAILED_CANONICAL_ACCEPTANCE", "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL");
    }

    @Test
    void derivesDiscountSuggestionFromPreDiscountAmountAndGrossTotal() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();

        assertThat(suggestion(result, "/lineItems/item-0001/discountAmount", "0.99").reasons())
                .contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_GROSS_TOTAL");
    }

    @Test
    void derivedDiscountSuggestionIsNoMoreConfidentThanAmountSuggestion() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();
        FieldSuggestion amountSuggestion = suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00");
        FieldSuggestion discountSuggestion = suggestion(result, "/lineItems/item-0001/discountAmount", "0.99");

        assertThat(discountSuggestion.confidence()).isLessThanOrEqualTo(amountSuggestion.confidence());
    }

    @Test
    void derivesFinalAmountSuggestionFromSingleItemDocumentTotalAndPayment() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();

        assertThat(suggestion(result, "/lineItems/item-0001/finalAmount", "39.01").reasons())
                .contains("DERIVED_FROM_SINGLE_ITEM_DOCUMENT_TOTAL", "PAYMENT_RECONCILES_TO_GROSS");
    }

    @Test
    void belowThresholdAmountIsMarkedAsSuggestedReviewField() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmountAndPayment();

        assertThat(result.review().fields())
                .extracting(ReviewField::path, ReviewField::state)
                .contains(tuple("/lineItems/item-0001/preDiscountAmount", ReviewFieldState.SUGGESTED));
    }

    // Targeted OCR amount candidate below the canonical threshold.

    @Test
    void targetedOcrCandidateBelowCanonicalThresholdKeepsTargetedProvenanceAsSuggestion() {
        assertThat(targetedOcrAmountSuggestion().source()).isEqualTo(SuggestionSource.TARGETED_OCR);
    }

    @Test
    void targetedOcrSuggestionStaysBelowCanonicalConfidence() {
        assertThat(targetedOcrAmountSuggestion().confidence()).isLessThan(0.80);
    }

    @Test
    void targetedOcrSuggestionKeepsRegionEvidenceIds() {
        assertThat(targetedOcrAmountSuggestion().evidenceIds()).contains("roi-p01-amount-0001:row-0001", "roi-amount-t1");
    }

    @Test
    void targetedOcrSuggestionExplainsRegionCellColumnAndJointRanking() {
        assertThat(targetedOcrAmountSuggestion().reasons())
                .contains("TARGETED_OCR_REGION", "NUMERIC_CELL_OCR", "SEMANTIC_COLUMN_AMOUNT", "JOINT_FINANCIAL_SUGGESTION_RANKING", "REVIEW_ONLY_DOES_NOT_MUTATE_CANONICAL");
    }

    // Joint ranking of competing amount and discount candidates.

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "/lineItems/item-0001/preDiscountAmount, 40.00",
            "/lineItems/item-0001/discountAmount, 0.99",
            "/adjustments/adjustment-0001/amount, 0.99",
            "/lineItems/item-0001/finalAmount, 39.01"
    })
    void jointlyRanksItemAmountDiscountAndFinalAmountSuggestions(String fieldPath, String normalizedValue) {
        ReviewSuggestionResult result = suggestFromCompetingAmountAndDiscountCandidates();

        assertThat(firstSuggestion(result, fieldPath).normalizedValue()).isEqualTo(normalizedValue);
    }

    @ParameterizedTest(name = "{0} from {1}")
    @CsvSource({
            "/lineItems/item-0001/preDiscountAmount, TARGETED_OCR",
            "/lineItems/item-0001/discountAmount, DERIVED"
    })
    void jointlyRankedSuggestionsRecordTheirSource(String fieldPath, SuggestionSource source) {
        ReviewSuggestionResult result = suggestFromCompetingAmountAndDiscountCandidates();

        assertThat(firstSuggestion(result, fieldPath).source()).isEqualTo(source);
    }

    @Test
    void jointlyRankedAmountSuggestionReconcilesWithDiscountAndFinalAmount() {
        ReviewSuggestionResult result = suggestFromCompetingAmountAndDiscountCandidates();

        assertThat(firstSuggestion(result, "/lineItems/item-0001/preDiscountAmount").reasons())
                .contains("JOINT_FINANCIAL_SUGGESTION_RANKING", "AMOUNT_DISCOUNT_FINAL_RECONCILES");
    }

    @Test
    void jointlyRankedLineDiscountIsDerivedAndSupportedByNearbyOcrDiscount() {
        ReviewSuggestionResult result = suggestFromCompetingAmountAndDiscountCandidates();

        assertThat(firstSuggestion(result, "/lineItems/item-0001/discountAmount").reasons())
                .contains("DERIVED_FROM_PRE_DISCOUNT_AMOUNT_AND_GROSS_TOTAL", "DERIVED_DISCOUNT_SUPPORTED_BY_NEARBY_OCR_DISCOUNT_CANDIDATE");
    }

    @Test
    void jointRankingDoesNotSuggestDiscountImpliedByRejectedAmount() {
        assertThat(suggestFromCompetingAmountAndDiscountCandidates().suggestions())
                .noneMatch(suggestion -> "10.39".equals(suggestion.normalizedValue()));
    }

    @Test
    void jointRankingStillOffersPrintedDiscountAsAlternativeSuggestion() {
        assertThat(suggestFromCompetingAmountAndDiscountCandidates().suggestions())
                .anyMatch(suggestion -> "/adjustments/adjustment-0001/amount".equals(suggestion.path())
                        && "0.94".equals(suggestion.normalizedValue()));
    }

    // Weak or contradictory candidates.

    @Test
    void weakGarbageCandidateDoesNotBecomePreDiscountAmount() {
        LineItem item = parseGarbledFuelRowWithWeakTargetedToken().lineItems().getFirst();

        assertThat(item.preDiscountAmount()).isNull();
    }

    @Test
    void weakGarbageCandidatesDoNotBecomeReviewSuggestions() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithWeakTargetedToken();

        assertThat(result.review().suggestions())
                .noneMatch(suggestion -> "1".equals(suggestion.normalizedValue()) || "1.00".equals(suggestion.normalizedValue()));
    }

    @Test
    void contradictoryCandidatesDoNotBecomePreDiscountAmount() {
        LineItem item = parseFuelRowWithContradictoryAmounts().lineItems().getFirst();

        assertThat(item.preDiscountAmount()).isNull();
    }

    @Test
    void contradictoryCandidatesAreNotPresentedAsConfidentSuggestions() {
        InvoiceExtractionResult result = parseFuelRowWithContradictoryAmounts();

        assertThat(result.review().suggestions())
                .noneMatch(suggestion -> "/lineItems/item-0001/preDiscountAmount".equals(suggestion.path())
                        && "1.00".equals(suggestion.normalizedValue()));
    }

    // Accepting a review suggestion.

    @Test
    void acceptingSuggestionCreatesUserConfirmedReviewData() {
        FieldSuggestion suggestion = suggestion(parseGarbledFuelRowWithLowConfidenceAmount(), "/lineItems/item-0001/preDiscountAmount", "40.00");

        ReviewedFieldValue reviewed = suggestion.accept("40.00");

        assertThat(reviewed)
                .returns(ReviewFieldState.USER_CONFIRMED, from(ReviewedFieldValue::state))
                .returns(SuggestionSource.USER_CONFIRMED, from(ReviewedFieldValue::source))
                .returns(suggestion, from(ReviewedFieldValue::originalSuggestion));
    }

    @Test
    void acceptingSuggestionRecordsUserAcceptanceReason() {
        FieldSuggestion suggestion = suggestion(parseGarbledFuelRowWithLowConfidenceAmount(), "/lineItems/item-0001/preDiscountAmount", "40.00");

        ReviewedFieldValue reviewed = suggestion.accept("40.00");

        assertThat(reviewed.reasons()).contains("USER_ACCEPTED_REVIEW_SUGGESTION");
    }

    @Test
    void acceptingSuggestionDoesNotMutateExtractedLineItem() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmount();

        suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00").accept("40.00");

        assertThat(result.lineItems().getFirst().preDiscountAmount()).isNull();
    }

    @Test
    void acceptingSuggestionDoesNotMutateExtractedEvidence() {
        InvoiceExtractionResult result = parseGarbledFuelRowWithLowConfidenceAmount();
        List<CandidateValue> originalEvidence = result.evidence().candidates();

        suggestion(result, "/lineItems/item-0001/preDiscountAmount", "40.00").accept("40.00");

        assertThat(result.evidence().candidates()).isEqualTo(originalEvidence);
    }

    // Ambiguous multi-item document with one discount row.

    @Test
    void keepsBothItemsOfAmbiguousMultiItemDocument() {
        assertThat(parseAmbiguousMultiItemDocumentWithDiscount().lineItems()).hasSize(2);
    }

    @Test
    void keepsSingleDiscountRowOfAmbiguousMultiItemDocument() {
        assertThat(parseAmbiguousMultiItemDocumentWithDiscount().adjustments()).hasSize(1);
    }

    @Test
    void doesNotAutomaticallyAttachDiscountInAmbiguousMultiItemDocument() {
        Adjustment adjustment = parseAmbiguousMultiItemDocumentWithDiscount().adjustments().getFirst();

        assertThat(adjustment.appliesToLineItemId()).isNull();
    }

    @Test
    void doesNotApplyAmbiguousDiscountToFuelItem() {
        LineItem fuelItem = parseAmbiguousMultiItemDocumentWithDiscount().lineItems().get(1);

        assertThat(fuelItem.discountAmount()).isNull();
    }

    // ISP fuel metadata row.

    @Test
    void ispMetadataNumberDoesNotCreateItemQuantityWithoutProductRowSupport() {
        LineItem item = parseGarbledFuelRowFollowedByIspMetadata().lineItems().getFirst();

        assertThat(item.quantity()).isNull();
    }

    @Test
    void ispMetadataNumberIsNotOfferedAsItemQuantityCandidate() {
        InvoiceExtractionResult result = parseGarbledFuelRowFollowedByIspMetadata();

        assertThat(result.evidence().candidates())
                .noneMatch(candidate -> "/lineItems/item-0001/quantity".equals(candidate.fieldPath())
                        && "19.81".equals(candidate.normalizedValue()));
    }

    // Scenarios (arrange only, no asserts).

    private InvoiceExtractionResult parseSupportedFuelItemWithPrintedDiscount() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "UN", 0.30), token("h3", "QTD", 0.42), token("h4", "P.UNIT", 0.58), token("h5", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20), token("d3", "0,99", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78)),
                line("payment", 5, 0.60, token("p1", "CARTAO", 0.05), token("p2", "BANCARIO", 0.20), token("p3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseGarbledFuelRowWithTargetedTokenInAmountColumn() {
        return parser.parse(inputWithAttempts(List.of(
                targetedItemRowAttempt("roi-p01-0001", "1", List.of("row-0001"),
                        new TextToken("roi-t1", 1, "1", 0.78, 0.25, 0.02, 0.02, 0.95, EvidenceSource.OCR))
        ),
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseSupportedFuelItemWithoutDiscount() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "UN", 0.30), token("h3", "QTD", 0.42), token("h4", "P.UNIT", 0.58), token("h5", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "40,00", 0.78))
        ));
    }

    private InvoiceExtractionResult parseSingleItemBelowDocumentTotal() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "1,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseSupportedFuelItemWithContradictingPrintedDiscount() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "0,94", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseSupportedFuelItemWithUnprintedDiscount() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseGarbledFuelRowWithUnprintedDiscount() {
        return parser.parse(input(
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseGarbledFuelRowWithLowConfidenceAmountAndPayment() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "40,00", 0.78, 0.30), token("i8", "@", 0.88)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78)),
                line("payment", 5, 0.60, token("p1", "CARTAO", 0.05), token("p2", "BANCARIO", 0.20), token("p3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseGarbledFuelRowWithLowConfidenceAmount() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "QTD", 0.42), token("h3", "P.UNIT", 0.58), token("h4", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "40,00", 0.78, 0.30), token("i8", "@", 0.88)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseGarbledFuelRowWithWeakTargetedToken() {
        return parser.parse(inputWithAttempts(List.of(
                targetedItemRowAttempt("roi-p01-0001", "1", List.of("row-0001"),
                        new TextToken("roi-t1", 1, "1", 0.25, 0.02, 0.02, 0.02, 0.95, EvidenceSource.OCR))
        ),
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("discount", 2, 0.30, token("d1", "DESCONTO", 0.05), token("d2", "IMEDIATO", 0.20)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseFuelRowWithContradictoryAmounts() {
        return parser.parse(input(
                line("header", 1, 0.20, token("h1", "ARTIGO", 0.05), token("h2", "VALOR", 0.78)),
                line("item", 2, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "1,00", 0.78), token("i3", "2,00", 0.58), token("i4", "3,00", 0.42)),
                line("discount", 3, 0.30, token("d1", "DESCONTO", 0.05)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseAmbiguousMultiItemDocumentWithDiscount() {
        return parser.parse(input(
                line("itemA", 1, 0.25, token("a1", "AGUA", 0.05), token("a2", "1,00", 0.78)),
                line("itemB", 2, 0.30, token("i1", "GASOLINA", 0.05), token("i2", "19,81", 0.42), token("i3", "L", 0.50), token("i4", "2,019", 0.58), token("i5", "40,00", 0.78)),
                line("discount", 3, 0.35, token("d1", "DESCONTO", 0.05), token("d2", "0,99", 0.78)),
                line("total", 4, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "40,01", 0.78))
        ));
    }

    private InvoiceExtractionResult parseGarbledFuelRowFollowedByIspMetadata() {
        return parser.parse(input(
                line("item", 1, 0.25, token("i1", "GASOLINRG", 0.05), token("i2", "-", 0.18), token("i3", "3", 0.32), token("i4", "14.41", 0.42), token("i5", "4", 0.54), token("i6", "2019", 0.64), token("i7", "49,40", 0.78), token("i8", "@", 0.88)),
                line("isp", 2, 0.35, token("s1", "ISP", 0.05), token("s2", "0.610E/LT", 0.20), token("s3", "19,81", 0.42), token("s4", "12,08", 0.78)),
                line("total", 3, 0.55, token("t1", "TOTAL", 0.05), token("t2", "EUROS", 0.20), token("t3", "39,01", 0.78))
        ));
    }

    private FieldSuggestion targetedOcrAmountSuggestion() {
        return suggestReview(List.of(targetedOcrAmountCandidate()))
                .suggestions()
                .stream()
                .filter(suggestion -> "/lineItems/item-0001/preDiscountAmount".equals(suggestion.path()))
                .filter(suggestion -> "40.00".equals(suggestion.normalizedValue()))
                .findFirst()
                .orElseThrow();
    }

    private ReviewSuggestionResult suggestFromCompetingAmountAndDiscountCandidates() {
        return suggestReview(List.of(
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
                targetedOcrAmountCandidate(),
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
        ));
    }

    private ReviewSuggestionResult suggestReview(List<CandidateValue> candidates) {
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
        return new ReviewSuggestionService().suggest(
                List.of(item),
                List.of(adjustment),
                new Amounts(null, null, null, null, null, new BigDecimal("39.01"), null, null, null),
                candidates,
                new ValidationResult(ArithmeticStatus.NOT_ENOUGH_DATA, List.of(), List.of(), List.of(), List.of(), List.of())
        );
    }

    private CandidateValue targetedOcrAmountCandidate() {
        return new CandidateValue(
                "/lineItems/item-0001/preDiscountAmount",
                "40,00",
                "40.00",
                EvidenceSource.OCR,
                List.of("roi-p01-amount-0001:row-0001", "roi-amount-t1"),
                0.49,
                List.of("OCR_NUMERIC_VALUE", "TARGETED_OCR_REGION", "NUMERIC_CELL_OCR", "SEMANTIC_COLUMN_AMOUNT", "MONEY_AMOUNT_SHAPE"),
                "roi-p01-amount-0001"
        );
    }

    private CandidateValue rawPreDiscountAmountCandidate(InvoiceExtractionResult result) {
        return result.evidence().candidates()
                .stream()
                .filter(candidate -> "/lineItems/item-0001/preDiscountAmount".equals(candidate.fieldPath()))
                .filter(candidate -> "40.00".equals(candidate.normalizedValue()))
                .filter(candidate -> !candidate.reasons().contains("QUANTITY_UNIT_PRICE_RECONCILES"))
                .findFirst()
                .orElseThrow();
    }

    // Lookups and input builders.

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

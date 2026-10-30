package pt.finances.management.invoice.parser;

import org.junit.jupiter.api.Test;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.Payment;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ValidationResult;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReconciliationServiceTest {

    private static final String LINE_TOTALS_RULE = "LINE_TOTALS_RECONCILE_TO_GROSS";
    private static final String PAYMENT_RULE = "PAYMENT_RECONCILES_TO_GROSS";

    private final ReconciliationService reconciliationService = new ReconciliationService();

    @Test
    void validatesLineTotalsAndGrossTotalsUsingBigDecimal() {
        ValidationResult result = validateFuelLineMatchingGrossTotal();

        assertThat(result.arithmeticStatus()).isEqualTo(ArithmeticStatus.VALID);
    }

    @Test
    void bigDecimalLineAndGrossTotalsPassQuantityUnitPriceAndGrossRules() {
        ValidationResult result = validateFuelLineMatchingGrossTotal();

        assertThat(result.passedRules()).contains("LINE_QUANTITY_UNIT_PRICE_TOTAL", LINE_TOTALS_RULE);
    }

    @Test
    void bigDecimalLineAndGrossTotalsFailNoRules() {
        ValidationResult result = validateFuelLineMatchingGrossTotal();

        assertThat(result.failedRules()).isEmpty();
    }

    @Test
    void missingLineItemAmountsLeaveArithmeticStatusWithNotEnoughData() {
        ValidationResult result = validateLineItemWithoutAmounts();

        assertThat(result.arithmeticStatus()).isEqualTo(ArithmeticStatus.NOT_ENOUGH_DATA);
    }

    @Test
    void missingLineItemAmountsLeaveLineTotalsCheckWithNotEnoughData() {
        ValidationResult result = validateLineItemWithoutAmounts();

        assertThat(statusFor(result, LINE_TOTALS_RULE)).isEqualTo(ReconciliationCheckStatus.NOT_ENOUGH_DATA);
    }

    @Test
    void missingLineItemAmountsDoNotFailLineTotalsRule() {
        ValidationResult result = validateLineItemWithoutAmounts();

        assertThat(result.failedRules()).doesNotContain(LINE_TOTALS_RULE);
    }

    @Test
    void missingLineItemAmountsAreNotTreatedAsZero() {
        ValidationResult result = validateLineItemWithoutAmounts();

        assertThat(result.differences()).noneMatch(difference ->
                LINE_TOTALS_RULE.equals(difference.rule())
                        && BigDecimal.ZERO.compareTo(difference.expected()) == 0
        );
    }

    @Test
    void knownZeroLineItemAmountCanReconcileToKnownZeroGrossTotal() {
        ValidationResult result = validateKnownZeroAmounts();

        assertThat(result.arithmeticStatus()).isEqualTo(ArithmeticStatus.VALID);
    }

    @Test
    void knownZeroLineItemAmountPassesLineTotalsCheck() {
        ValidationResult result = validateKnownZeroAmounts();

        assertThat(statusFor(result, LINE_TOTALS_RULE)).isEqualTo(ReconciliationCheckStatus.PASSED);
    }

    @Test
    void knownZeroLineItemAmountListsLineTotalsRuleAsPassed() {
        ValidationResult result = validateKnownZeroAmounts();

        assertThat(result.passedRules()).contains(LINE_TOTALS_RULE);
    }

    @Test
    void knownZeroLineItemAmountFailsNoRules() {
        ValidationResult result = validateKnownZeroAmounts();

        assertThat(result.failedRules()).isEmpty();
    }

    @Test
    void knownLineItemMismatchFailsWhenAllRequiredOperandsAreKnown() {
        ValidationResult result = validateKnownLineItemMismatch();

        assertThat(result.arithmeticStatus()).isEqualTo(ArithmeticStatus.FAILED);
    }

    @Test
    void knownLineItemMismatchFailsLineTotalsCheck() {
        ValidationResult result = validateKnownLineItemMismatch();

        assertThat(statusFor(result, LINE_TOTALS_RULE)).isEqualTo(ReconciliationCheckStatus.FAILED);
    }

    @Test
    void knownLineItemMismatchListsLineTotalsRuleAsFailed() {
        ValidationResult result = validateKnownLineItemMismatch();

        assertThat(result.failedRules()).contains(LINE_TOTALS_RULE);
    }

    @Test
    void partialLineItemAmountsLeaveArithmeticStatusWithNotEnoughData() {
        ValidationResult result = validatePartialLineItemAmounts();

        assertThat(result.arithmeticStatus()).isEqualTo(ArithmeticStatus.NOT_ENOUGH_DATA);
    }

    @Test
    void partialLineItemAmountsLeaveLineTotalsCheckWithNotEnoughData() {
        ValidationResult result = validatePartialLineItemAmounts();

        assertThat(statusFor(result, LINE_TOTALS_RULE)).isEqualTo(ReconciliationCheckStatus.NOT_ENOUGH_DATA);
    }

    @Test
    void partialLineItemAmountsAreNotTreatedAsContradictions() {
        ValidationResult result = validatePartialLineItemAmounts();

        assertThat(result.failedRules()).doesNotContain(LINE_TOTALS_RULE);
    }

    @Test
    void paymentsReconcileIndependentlyWhenLineItemAmountsAreUnavailable() {
        ValidationResult result = validateCardPaymentWithoutLineItemAmounts();

        assertThat(result.arithmeticStatus()).isNotEqualTo(ArithmeticStatus.FAILED);
    }

    @Test
    void unavailableLineItemAmountsLeaveLineTotalsCheckWithNotEnoughDataWhenPaymentIsKnown() {
        ValidationResult result = validateCardPaymentWithoutLineItemAmounts();

        assertThat(statusFor(result, LINE_TOTALS_RULE)).isEqualTo(ReconciliationCheckStatus.NOT_ENOUGH_DATA);
    }

    @Test
    void completedPaymentPassesPaymentReconciliationCheck() {
        ValidationResult result = validateCardPaymentWithoutLineItemAmounts();

        assertThat(statusFor(result, PAYMENT_RULE)).isEqualTo(ReconciliationCheckStatus.PASSED);
    }

    @Test
    void unavailableLineItemAmountsDoNotFailLineTotalsRuleWhenPaymentIsKnown() {
        ValidationResult result = validateCardPaymentWithoutLineItemAmounts();

        assertThat(result.failedRules()).doesNotContain(LINE_TOTALS_RULE);
    }

    @Test
    void completedPaymentListsPaymentRulesAsPassed() {
        ValidationResult result = validateCardPaymentWithoutLineItemAmounts();

        assertThat(result.passedRules()).contains("COMPLETED_PAYMENTS_EQUAL_AMOUNT_PAID", PAYMENT_RULE);
    }

    private ValidationResult validateFuelLineMatchingGrossTotal() {
        LineItem item = new LineItem(
                "item-0001",
                "PRODUCT",
                "Gasoleo Simples",
                new BigDecimal("31.22"),
                "L",
                new BigDecimal("1.570"),
                null,
                null,
                new BigDecimal("49.02"),
                new BigDecimal("49.02"),
                null,
                "fuel",
                0.9,
                List.of("row-0002"),
                null,
                null
        );
        Amounts amounts = new Amounts(
                null,
                null,
                null,
                new BigDecimal("39.85"),
                new BigDecimal("9.17"),
                new BigDecimal("49.02"),
                null,
                null,
                null
        );

        return reconciliationService.validate(amounts, List.of(item), List.of());
    }

    private ValidationResult validateLineItemWithoutAmounts() {
        LineItem item = item("item-0001", null, null);
        Amounts amounts = amounts(new BigDecimal("39.01"), null);

        return reconciliationService.validate(amounts, List.of(item), List.of());
    }

    private ValidationResult validateKnownZeroAmounts() {
        LineItem item = item("item-0001", BigDecimal.ZERO, BigDecimal.ZERO);
        Amounts amounts = new Amounts(null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null, null, null);

        return reconciliationService.validate(amounts, List.of(item), List.of());
    }

    private ValidationResult validateKnownLineItemMismatch() {
        LineItem item = item("item-0001", new BigDecimal("42.00"), new BigDecimal("42.00"));
        Amounts amounts = amounts(new BigDecimal("39.01"), null);

        return reconciliationService.validate(amounts, List.of(item), List.of());
    }

    private ValidationResult validatePartialLineItemAmounts() {
        LineItem known = item("item-0001", new BigDecimal("20.00"), new BigDecimal("20.00"));
        LineItem unknown = item("item-0002", null, null);
        Amounts amounts = amounts(new BigDecimal("39.01"), null);

        return reconciliationService.validate(amounts, List.of(known, unknown), List.of());
    }

    private ValidationResult validateCardPaymentWithoutLineItemAmounts() {
        LineItem item = item("item-0001", null, null);
        Payment payment = new Payment(
                "payment-0001",
                "CARD",
                "COMPLETED",
                new BigDecimal("39.01"),
                null,
                null,
                null,
                0.93,
                List.of("row-0019")
        );
        Amounts amounts = amounts(new BigDecimal("39.01"), new BigDecimal("39.01"));

        return reconciliationService.validate(amounts, List.of(item), List.of(payment));
    }

    private Amounts amounts(BigDecimal grossTotal, BigDecimal amountPaid) {
        return new Amounts(null, null, null, null, null, grossTotal, amountPaid, null, null);
    }

    private LineItem item(String id, BigDecimal grossAmount, BigDecimal printedLineTotal) {
        return new LineItem(
                id,
                "PRODUCT",
                "Item",
                null,
                null,
                null,
                null,
                null,
                grossAmount,
                printedLineTotal,
                null,
                "general",
                0.8,
                List.of("row-" + id),
                null,
                null
        );
    }

    private ReconciliationCheckStatus statusFor(ValidationResult result, String code) {
        return result.checks()
                .stream()
                .filter(check -> code.equals(check.code()))
                .findFirst()
                .orElseThrow()
                .status();
    }
}

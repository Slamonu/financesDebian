package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.Payment;
import pt.finances.management.invoice.model.ReconciliationCheck;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReconciliationDifference;
import pt.finances.management.invoice.model.ValidationResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ReconciliationService {

    private static final BigDecimal CENT_TOLERANCE = new BigDecimal("0.02");
    private static final BigDecimal QUANTITY_TOLERANCE = new BigDecimal("0.05");

    public ValidationResult validate(Amounts amounts, List<LineItem> lineItems, List<Payment> payments) {
        return validate(amounts, lineItems, List.of(), payments);
    }

    public ValidationResult validate(Amounts amounts, List<LineItem> lineItems, List<Adjustment> adjustments, List<Payment> payments) {
        Amounts safeAmounts = amounts == null ? emptyAmounts() : amounts;
        List<LineItem> safeLineItems = lineItems == null ? List.of() : lineItems;
        List<Adjustment> safeAdjustments = adjustments == null ? List.of() : adjustments;
        List<Payment> safePayments = payments == null ? List.of() : payments;

        List<ReconciliationCheck> checks = new ArrayList<>();
        List<ReconciliationDifference> differences = new ArrayList<>();
        List<String> passedRules = new ArrayList<>();
        List<String> failedRules = new ArrayList<>();
        List<String> conflictingFields = new ArrayList<>();

        for (LineItem item : safeLineItems) {
            if (item.quantity() != null && item.unitPrice() != null && item.printedLineTotal() != null) {
                BigDecimal expected = item.quantity().multiply(item.unitPrice()).setScale(2, RoundingMode.HALF_UP);
                assertClose(
                        "LINE_QUANTITY_UNIT_PRICE_TOTAL",
                        "/lineItems/%s/printedLineTotal".formatted(item.id()),
                        expected,
                        item.printedLineTotal(),
                        QUANTITY_TOLERANCE,
                        differences,
                        passedRules,
                        failedRules,
                        conflictingFields,
                        checks,
                        item.evidenceIds()
                );
            }
            if (item.netAmount() != null && item.taxAmount() != null && item.grossAmount() != null) {
                BigDecimal expected = item.netAmount().add(item.taxAmount()).setScale(2, RoundingMode.HALF_UP);
                assertClose(
                        "LINE_NET_PLUS_TAX_EQUALS_GROSS",
                        "/lineItems/%s/grossAmount".formatted(item.id()),
                        expected,
                        item.grossAmount(),
                        CENT_TOLERANCE,
                        differences,
                        passedRules,
                        failedRules,
                        conflictingFields,
                        checks,
                        item.evidenceIds()
                );
            }
        }

        if (hasAny(safeAmounts.netTotal(), safeAmounts.taxTotal(), safeAmounts.grossTotal())) {
            if (safeAmounts.netTotal() == null || safeAmounts.taxTotal() == null || safeAmounts.grossTotal() == null) {
                addNotEnoughData(
                        "NET_PLUS_TAX_EQUALS_GROSS",
                        safeAmounts.grossTotal(),
                        CENT_TOLERANCE,
                        checks,
                        List.of(),
                        missingAmountReasons(
                                safeAmounts.netTotal() == null ? "MISSING_NET_TOTAL" : null,
                                safeAmounts.taxTotal() == null ? "MISSING_TAX_TOTAL" : null,
                                safeAmounts.grossTotal() == null ? "MISSING_GROSS_TOTAL" : null
                        )
                );
            } else {
                BigDecimal expected = safeAmounts.netTotal().add(safeAmounts.taxTotal()).setScale(2, RoundingMode.HALF_UP);
                assertClose(
                        "NET_PLUS_TAX_EQUALS_GROSS",
                        "/amounts/grossTotal",
                        expected,
                        safeAmounts.grossTotal(),
                        CENT_TOLERANCE,
                        differences,
                        passedRules,
                        failedRules,
                        conflictingFields,
                        checks,
                        List.of()
                );
            }
        }

        if (!safeLineItems.isEmpty()) {
            MonetaryAggregate itemTotal = lineItemTotal(safeLineItems);
            MonetaryAggregate discounts = adjustmentTotal(safeAdjustments, safeAmounts.discountTotal(), "DISCOUNT");
            MonetaryAggregate fees = adjustmentTotal(safeAdjustments, safeAmounts.feeTotal(), "FEE");
            if (safeAmounts.grossTotal() == null || !itemTotal.isComplete() || !discounts.isComplete() || !fees.isComplete()) {
                List<String> reasons = new ArrayList<>();
                if (safeAmounts.grossTotal() == null) {
                    reasons.add("MISSING_GROSS_TOTAL");
                }
                appendAggregateReasons(reasons, "LINE_ITEM_AMOUNT", itemTotal);
                appendAggregateReasons(reasons, "DISCOUNT_AMOUNT", discounts);
                appendAggregateReasons(reasons, "FEE_AMOUNT", fees);
                addNotEnoughData(
                        "LINE_TOTALS_RECONCILE_TO_GROSS",
                        safeAmounts.grossTotal(),
                        CENT_TOLERANCE,
                        checks,
                        itemTotal.evidenceIds(),
                        reasons
                );
            } else {
                BigDecimal expected = itemTotal.valueOrZero()
                        .subtract(discounts.valueOrZero())
                        .add(fees.valueOrZero())
                        .setScale(2, RoundingMode.HALF_UP);
                assertClose(
                        "LINE_TOTALS_RECONCILE_TO_GROSS",
                        "/amounts/grossTotal",
                        expected,
                        safeAmounts.grossTotal(),
                        CENT_TOLERANCE,
                        differences,
                        passedRules,
                        failedRules,
                        conflictingFields,
                        checks,
                        itemTotal.evidenceIds()
                );
            }
        }

        if (safeAmounts.amountPaid() != null && safeAmounts.balanceDue() != null && safeAmounts.grossTotal() != null) {
            BigDecimal expected = safeAmounts.amountPaid().add(safeAmounts.balanceDue()).setScale(2, RoundingMode.HALF_UP);
            assertClose(
                    "PAID_PLUS_BALANCE_EQUALS_GROSS",
                    "/amounts/grossTotal",
                    expected,
                    safeAmounts.grossTotal(),
                    CENT_TOLERANCE,
                    differences,
                    passedRules,
                    failedRules,
                    conflictingFields,
                    checks,
                    List.of()
            );
        }

        MonetaryAggregate paymentTotal = paymentTotal(safePayments);
        if (!safePayments.isEmpty() && safeAmounts.grossTotal() != null) {
            if (!paymentTotal.isComplete()) {
                addNotEnoughData(
                        "PAYMENT_RECONCILES_TO_GROSS",
                        safeAmounts.grossTotal(),
                        CENT_TOLERANCE,
                        checks,
                        paymentTotal.evidenceIds(),
                        List.of(
                                "KNOWN_PAYMENT_AMOUNT_COUNT=%d".formatted(paymentTotal.knownValueCount()),
                                "MISSING_PAYMENT_AMOUNT_COUNT=%d".formatted(paymentTotal.missingValueCount())
                        )
                );
            } else {
                assertClose(
                        "PAYMENT_RECONCILES_TO_GROSS",
                        "/amounts/grossTotal",
                        paymentTotal.valueOrZero(),
                        safeAmounts.grossTotal(),
                        CENT_TOLERANCE,
                        differences,
                        passedRules,
                        failedRules,
                        conflictingFields,
                        checks,
                        paymentTotal.evidenceIds()
                );
            }
        }

        if (!safePayments.isEmpty() && safeAmounts.amountPaid() != null) {
            if (!paymentTotal.isComplete()) {
                addNotEnoughData(
                        "COMPLETED_PAYMENTS_EQUAL_AMOUNT_PAID",
                        safeAmounts.amountPaid(),
                        CENT_TOLERANCE,
                        checks,
                        paymentTotal.evidenceIds(),
                        List.of(
                                "KNOWN_PAYMENT_AMOUNT_COUNT=%d".formatted(paymentTotal.knownValueCount()),
                                "MISSING_PAYMENT_AMOUNT_COUNT=%d".formatted(paymentTotal.missingValueCount())
                        )
                );
            } else {
                assertClose(
                        "COMPLETED_PAYMENTS_EQUAL_AMOUNT_PAID",
                        "/amounts/amountPaid",
                        paymentTotal.valueOrZero(),
                        safeAmounts.amountPaid(),
                        CENT_TOLERANCE,
                        differences,
                        passedRules,
                        failedRules,
                        conflictingFields,
                        checks,
                        paymentTotal.evidenceIds()
                );
            }
        }

        ArithmeticStatus status;
        boolean hasFailed = checks.stream().anyMatch(check -> check.status() == ReconciliationCheckStatus.FAILED);
        boolean hasPassed = checks.stream().anyMatch(check -> check.status() == ReconciliationCheckStatus.PASSED);
        boolean hasNotEnoughData = checks.stream().anyMatch(check -> check.status() == ReconciliationCheckStatus.NOT_ENOUGH_DATA);
        if (hasFailed) {
            status = ArithmeticStatus.FAILED;
        } else if (hasPassed && hasNotEnoughData) {
            status = ArithmeticStatus.PARTIAL;
        } else if (hasPassed) {
            status = ArithmeticStatus.VALID;
        } else {
            status = ArithmeticStatus.NOT_ENOUGH_DATA;
        }

        return new ValidationResult(status, checks, differences, passedRules, failedRules, conflictingFields);
    }

    private Amounts emptyAmounts() {
        return new Amounts(null, null, null, null, null, null, null, null, null);
    }

    private MonetaryAggregate lineItemTotal(List<LineItem> lineItems) {
        BigDecimal total = BigDecimal.ZERO;
        int known = 0;
        int missing = 0;
        List<String> evidenceIds = new ArrayList<>();
        for (LineItem item : lineItems) {
            evidenceIds.addAll(item.evidenceIds());
            BigDecimal amount = item.printedLineTotal() != null ? item.printedLineTotal() : item.grossAmount();
            if (amount == null) {
                missing++;
                continue;
            }
            known++;
            total = total.add(amount);
        }
        return new MonetaryAggregate(known > 0 ? scaleMoney(total) : null, known, missing, evidenceIds);
    }

    private MonetaryAggregate adjustmentTotal(List<Adjustment> adjustments, BigDecimal fallbackTotal, String type) {
        List<Adjustment> matching = adjustments.stream()
                .filter(adjustment -> type.equals(adjustment.type()))
                .toList();
        if (matching.isEmpty()) {
            if (fallbackTotal != null) {
                return new MonetaryAggregate(scaleMoney(fallbackTotal), 1, 0, List.of());
            }
            return MonetaryAggregate.knownZero();
        }

        BigDecimal total = BigDecimal.ZERO;
        int known = 0;
        int missing = 0;
        List<String> evidenceIds = new ArrayList<>();
        for (Adjustment adjustment : matching) {
            evidenceIds.addAll(adjustment.evidenceIds());
            if (adjustment.amount() == null) {
                missing++;
                continue;
            }
            known++;
            total = total.add(adjustment.amount());
        }
        return new MonetaryAggregate(known > 0 ? scaleMoney(total) : null, known, missing, evidenceIds);
    }

    private MonetaryAggregate paymentTotal(List<Payment> payments) {
        BigDecimal total = BigDecimal.ZERO;
        int known = 0;
        int missing = 0;
        List<String> evidenceIds = new ArrayList<>();
        for (Payment payment : payments) {
            if (payment.status() != null && !"COMPLETED".equals(payment.status().toUpperCase(Locale.ROOT))) {
                continue;
            }
            evidenceIds.addAll(payment.evidenceIds());
            if (payment.amount() == null) {
                missing++;
                continue;
            }
            known++;
            total = total.add(payment.amount());
        }
        return new MonetaryAggregate(known > 0 ? scaleMoney(total) : null, known, missing, evidenceIds);
    }

    private void addNotEnoughData(String rule,
                                  BigDecimal actual,
                                  BigDecimal tolerance,
                                  List<ReconciliationCheck> checks,
                                  List<String> evidenceIds,
                                  List<String> reasons) {
        checks.add(new ReconciliationCheck(
                rule,
                ReconciliationCheckStatus.NOT_ENOUGH_DATA,
                null,
                actual == null ? null : scaleMoney(actual),
                null,
                tolerance,
                evidenceIds,
                reasons
        ));
    }

    private void appendAggregateReasons(List<String> reasons, String label, MonetaryAggregate aggregate) {
        if (aggregate.isComplete()) {
            return;
        }
        reasons.add("KNOWN_%s_COUNT=%d".formatted(label, aggregate.knownValueCount()));
        reasons.add("MISSING_%s_COUNT=%d".formatted(label, aggregate.missingValueCount()));
    }

    private List<String> missingAmountReasons(String... reasons) {
        List<String> result = new ArrayList<>();
        for (String reason : reasons) {
            if (reason != null) {
                result.add(reason);
            }
        }
        return result;
    }

    private boolean hasAny(BigDecimal... values) {
        for (BigDecimal value : values) {
            if (value != null) {
                return true;
            }
        }
        return false;
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private void assertClose(String rule,
                             String path,
                             BigDecimal expected,
                             BigDecimal actual,
                             BigDecimal tolerance,
                             List<ReconciliationDifference> differences,
                             List<String> passedRules,
                             List<String> failedRules,
                             List<String> conflictingFields,
                             List<ReconciliationCheck> checks,
                             List<String> evidenceIds) {
        BigDecimal scaledExpected = scaleMoney(expected);
        BigDecimal scaledActual = scaleMoney(actual);
        BigDecimal difference = scaledActual.subtract(scaledExpected).setScale(2, RoundingMode.HALF_UP);
        if (difference.abs().compareTo(tolerance) <= 0) {
            passedRules.add(rule);
            checks.add(new ReconciliationCheck(
                    rule,
                    ReconciliationCheckStatus.PASSED,
                    scaledExpected,
                    scaledActual,
                    difference,
                    tolerance,
                    evidenceIds,
                    List.of("WITHIN_TOLERANCE")
            ));
            return;
        }
        failedRules.add(rule);
        conflictingFields.add(path);
        differences.add(new ReconciliationDifference(rule, path, scaledExpected, scaledActual, difference));
        checks.add(new ReconciliationCheck(
                rule,
                ReconciliationCheckStatus.FAILED,
                scaledExpected,
                scaledActual,
                difference,
                tolerance,
                evidenceIds,
                List.of("DIFFERENCE_EXCEEDS_TOLERANCE")
        ));
    }

    private record MonetaryAggregate(
            BigDecimal value,
            int knownValueCount,
            int missingValueCount,
            List<String> evidenceIds
    ) {
        private MonetaryAggregate {
            evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        }

        static MonetaryAggregate knownZero() {
            return new MonetaryAggregate(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), 0, 0, List.of());
        }

        boolean isComplete() {
            return missingValueCount == 0;
        }

        BigDecimal valueOrZero() {
            return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : value;
        }
    }
}

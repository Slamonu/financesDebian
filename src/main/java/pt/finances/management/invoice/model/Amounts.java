package pt.finances.management.invoice.model;

import java.math.BigDecimal;

public record Amounts(
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal feeTotal,
        BigDecimal netTotal,
        BigDecimal taxTotal,
        BigDecimal grossTotal,
        BigDecimal amountPaid,
        BigDecimal balanceDue,
        BigDecimal roundingAmount
) {
}

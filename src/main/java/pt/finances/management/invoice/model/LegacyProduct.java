package pt.finances.management.invoice.model;

import java.math.BigDecimal;

public record LegacyProduct(
        String name,
        String transactionDate,
        String transactionTime,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        BigDecimal taxRate,
        String category,
        double confidence
) {
    public static LegacyProduct from(LineItem item) {
        return new LegacyProduct(
                item.name(),
                item.transactionDate(),
                item.transactionTime(),
                item.quantity(),
                item.unitPrice(),
                item.printedLineTotal() != null ? item.printedLineTotal() : item.grossAmount(),
                item.taxRate(),
                item.category(),
                item.confidence()
        );
    }
}

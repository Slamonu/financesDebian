package pt.finances.management.invoice.model;

import java.math.BigDecimal;

public record ReviewedLineItem(
        String id,
        String description,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal finalAmount,
        String category,
        LineItemSource source,
        String extractedLineItemId,
        LineItemReviewStatus reviewStatus
) {
}

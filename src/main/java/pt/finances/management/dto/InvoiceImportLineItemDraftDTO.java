package pt.finances.management.dto;

import java.math.BigDecimal;
import java.util.List;

public record InvoiceImportLineItemDraftDTO(
        String sourceId,
        String productName,
        String productCode,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal finalAmount,
        BigDecimal taxRate,
        double confidence,
        boolean needsReview,
        List<String> reviewReasons
) {
    public InvoiceImportLineItemDraftDTO {
        reviewReasons = reviewReasons == null ? List.of() : List.copyOf(reviewReasons);
    }
}

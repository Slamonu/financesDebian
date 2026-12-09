package pt.finances.management.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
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

    /** This line, needing review for one more reason (#109). */
    public InvoiceImportLineItemDraftDTO withReviewReason(String reason) {
        List<String> reasons = new ArrayList<>(reviewReasons);
        reasons.add(reason);
        return new InvoiceImportLineItemDraftDTO(sourceId, productName, productCode, quantity, unit, unitPrice,
                originalAmount, discountAmount, finalAmount, taxRate, confidence, true, reasons);
    }
}

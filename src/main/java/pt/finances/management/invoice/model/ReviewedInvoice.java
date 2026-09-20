package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ReviewedInvoice(
        String merchant,
        LocalDate date,
        String currency,
        String category,
        BigDecimal invoiceTotal,
        BigDecimal amountPaid,
        ReviewedSectionState documentReviewState,
        ReviewedSectionState lineItemsReviewState,
        List<ReviewedLineItem> reviewedLineItems
) {
    public ReviewedInvoice {
        reviewedLineItems = reviewedLineItems == null ? List.of() : List.copyOf(reviewedLineItems);
    }
}

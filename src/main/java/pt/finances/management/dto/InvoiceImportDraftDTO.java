package pt.finances.management.dto;

import java.math.BigDecimal;
import java.util.List;

public record InvoiceImportDraftDTO(
        String originalFilename,
        String contentType,
        String sourceType,
        String merchant,
        String merchantNif,
        String customerName,
        String customerNif,
        String invoiceNumber,
        String invoiceDate,
        String transactionDate,
        String currency,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal total,
        BigDecimal amountPaid,
        List<InvoiceImportTaxDraftDTO> taxes,
        List<InvoiceImportLineItemDraftDTO> lineItems,
        boolean reviewRequired,
        List<String> reviewReasons,
        List<String> validationMessages,
        List<String> warnings,
        double overallConfidence,
        String rawOcrText
) {
    public InvoiceImportDraftDTO {
        taxes = taxes == null ? List.of() : List.copyOf(taxes);
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        reviewReasons = reviewReasons == null ? List.of() : List.copyOf(reviewReasons);
        validationMessages = validationMessages == null ? List.of() : List.copyOf(validationMessages);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}

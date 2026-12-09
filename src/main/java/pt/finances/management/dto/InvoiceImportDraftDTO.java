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
        String rawOcrText,
        /* The invoice's ATCUD as read, normalised; null when none was read or it didn't look like one (#17). */
        String atcud,
        /* The account's saved purchase invoice with the same file or ATCUD, or null (#17). */
        DuplicatePurchaseInvoiceDTO duplicateOf
) {
    public InvoiceImportDraftDTO {
        taxes = taxes == null ? List.of() : List.copyOf(taxes);
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        reviewReasons = reviewReasons == null ? List.of() : List.copyOf(reviewReasons);
        validationMessages = validationMessages == null ? List.of() : List.copyOf(validationMessages);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    /** This draft with the header values the invoice's fiscal QR code gives (#109). */
    public InvoiceImportDraftDTO withFiscalValues(String merchantNif, String customerNif, String invoiceNumber,
                                                  String invoiceDate, BigDecimal subtotal, BigDecimal taxTotal,
                                                  BigDecimal total, String atcud, List<String> warnings) {
        return new InvoiceImportDraftDTO(originalFilename, contentType, sourceType, merchant, merchantNif, customerName,
                customerNif, invoiceNumber, invoiceDate, transactionDate, currency, subtotal, discountTotal, taxTotal, total,
                amountPaid, taxes, lineItems, reviewRequired, reviewReasons, validationMessages, warnings,
                overallConfidence, rawOcrText, atcud, duplicateOf);
    }

    /** This draft with its lines and review state after the line checks (#109). */
    public InvoiceImportDraftDTO withLineChecks(List<InvoiceImportLineItemDraftDTO> lineItems, boolean reviewRequired,
                                                List<String> reviewReasons) {
        return new InvoiceImportDraftDTO(originalFilename, contentType, sourceType, merchant, merchantNif, customerName,
                customerNif, invoiceNumber, invoiceDate, transactionDate, currency, subtotal, discountTotal, taxTotal, total,
                amountPaid, taxes, lineItems, reviewRequired, reviewReasons, validationMessages, warnings,
                overallConfidence, rawOcrText, atcud, duplicateOf);
    }

    /** This draft, saying which saved purchase invoice it duplicates (or none). */
    public InvoiceImportDraftDTO withDuplicateOf(DuplicatePurchaseInvoiceDTO duplicate) {
        return new InvoiceImportDraftDTO(originalFilename, contentType, sourceType, merchant, merchantNif, customerName,
                customerNif, invoiceNumber, invoiceDate, transactionDate, currency, subtotal, discountTotal, taxTotal, total,
                amountPaid, taxes, lineItems, reviewRequired, reviewReasons, validationMessages, warnings,
                overallConfidence, rawOcrText, atcud, duplicate);
    }
}

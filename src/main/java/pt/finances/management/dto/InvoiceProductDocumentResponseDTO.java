package pt.finances.management.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record InvoiceProductDocumentResponseDTO(
        Long id,
        String originalFilename,
        String contentType,
        long sizeBytes,
        Instant uploadedAt,
        Long vendorId,
        String vendorName,
        LocalDate purchaseDate,
        int productCount,
        List<InvoiceProductLineResponseDTO> products,
        BigDecimal total,
        Long expenseId,
        /* The total printed on the invoice, or null when none was given (#110). */
        BigDecimal invoiceTotal,
        /* Why the lines don't add up to the invoice total, when that was confirmed (#110). */
        String totalMismatchNote,
        /* The VAT total printed on the invoice, or null when none was given (#117). */
        BigDecimal vatTotal
) {
}

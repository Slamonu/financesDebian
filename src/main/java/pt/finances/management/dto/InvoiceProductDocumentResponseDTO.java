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
        Long expenseId
) {
}

package pt.finances.management.dto;

import java.time.Instant;
import java.util.List;

public record InvoiceProductDocumentResponseDTO(
        Long id,
        String originalFilename,
        String contentType,
        long sizeBytes,
        Instant uploadedAt,
        int productCount,
        List<InvoiceProductLineResponseDTO> products
) {
}

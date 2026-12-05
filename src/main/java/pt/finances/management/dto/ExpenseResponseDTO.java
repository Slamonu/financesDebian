package pt.finances.management.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ExpenseResponseDTO(
        Long id,
        BigDecimal amount,
        LocalDate date,
        String category,
        String description,
        String invoiceReviewMetadata,
        boolean hasInvoiceAttachment,
        String invoiceAttachmentFilename,
        String invoiceAttachmentContentType,
        Long categoryId,
        Long parentCategoryId,
        String parentCategory,
        String categoryPath,
        ExpenseInvoiceDTO invoice,
        Long personId,
        String personName,
        Long createdById,
        String createdByName,
        Instant createdAt,
        Long updatedById,
        String updatedByName,
        Instant updatedAt
) {
}

package pt.finances.management.dto;

import java.time.LocalDate;

/**
 * The saved purchase invoice a new one duplicates (#17). {@code reason} is {@code SAME_FILE} or {@code SAME_ATCUD}.
 */
public record DuplicatePurchaseInvoiceDTO(
        Long documentId,
        String vendorName,
        LocalDate purchaseDate,
        String reason
) {
}

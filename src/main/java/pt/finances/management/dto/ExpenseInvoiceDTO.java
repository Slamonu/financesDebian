package pt.finances.management.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The purchase invoice an expense was created from: where and when it was bought, and every line.
 * {@code total} is the sum of the line totals and always equals the expense amount.
 * Each line carries the category of its catalog product; the expense itself has none (issue #88).
 */
public record ExpenseInvoiceDTO(
        Long documentId,
        String vendorName,
        LocalDate purchaseDate,
        String originalFilename,
        BigDecimal total,
        List<ExpenseInvoiceLineDTO> lines
) {
}

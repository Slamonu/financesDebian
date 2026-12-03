package pt.finances.management.dto;

import java.math.BigDecimal;

/**
 * A line of the purchase invoice an expense was created from. The category is the one of the catalog product
 * the line is linked to (issue #88); it is null only for a line that isn't linked to a product.
 */
public record ExpenseInvoiceLineDTO(
        Long id,
        Long productId,
        String name,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal discountAmount,
        BigDecimal totalPrice,
        String notes,
        Long categoryId,
        Long parentCategoryId,
        String categoryPath
) {
}

package pt.finances.management.dto;

import java.math.BigDecimal;
import java.util.List;

public record ProductResponseDTO(
        Long id,
        String name,
        Long categoryId,
        String categoryName,
        String categoryPath,
        Long unitId,
        String unitName,
        BigDecimal defaultUnitPrice,
        String notes,
        List<ProductPurchaseSummaryDTO> purchases
) {
}

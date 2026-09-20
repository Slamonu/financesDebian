package pt.finances.management.dto;

import java.math.BigDecimal;

public record ProductResponseDTO(
        Long id,
        String name,
        Long categoryId,
        String categoryName,
        String categoryPath,
        Long unitId,
        String unitName,
        BigDecimal defaultUnitPrice,
        String notes
) {
}

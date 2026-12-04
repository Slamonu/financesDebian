package pt.finances.management.dto;

import pt.finances.management.enums.CategoryType;

public record CategoryResponseDTO(
        Long id,
        String name,
        CategoryType type,
        Long parentCategoryId,
        String parentCategoryName,
        String categoryPath,
        boolean excludedFromCharts
) {
}

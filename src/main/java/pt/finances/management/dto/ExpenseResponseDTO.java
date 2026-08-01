package pt.finances.management.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ExpenseResponseDTO(
        Long id,
        BigDecimal amount,
        LocalDate date,
        String category,
        String description,
        Long categoryId,
        Long parentCategoryId,
        String parentCategory,
        String categoryPath
) {
}

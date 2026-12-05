package pt.finances.management.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ProfitResponseDTO(
        Long id,
        BigDecimal amount,
        LocalDate date,
        String category,
        String description,
        Long categoryId,
        Long parentCategoryId,
        String parentCategory,
        String categoryPath,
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

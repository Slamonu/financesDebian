package pt.finances.management.mapper;

import org.springframework.stereotype.Component;
import pt.finances.management.dto.CategoryResponseDTO;
import pt.finances.management.entity.FinanceCategory;

import java.util.List;

@Component
public class CategoryMapper {

    public CategoryResponseDTO toResponseDTO(FinanceCategory category) {
        FinanceCategory parentCategory = category.getParentCategory();
        return new CategoryResponseDTO(
                category.getId(),
                category.getName(),
                category.getType(),
                parentCategory == null ? null : parentCategory.getId(),
                parentCategory == null ? null : parentCategory.getName(),
                parentCategory == null ? category.getName() : parentCategory.getName() + " / " + category.getName(),
                category.isExcludedFromCharts()
        );
    }

    public List<CategoryResponseDTO> toResponseDTOs(List<FinanceCategory> categories) {
        return categories.stream()
                .map(this::toResponseDTO)
                .toList();
    }
}

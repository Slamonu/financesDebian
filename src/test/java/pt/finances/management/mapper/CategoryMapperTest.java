package pt.finances.management.mapper;

import org.junit.jupiter.api.Test;
import pt.finances.management.entity.FinanceCategory;
import pt.finances.management.enums.CategoryType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for how a category is sent to the pages.
 */
class CategoryMapperTest {

    private final CategoryMapper mapper = new CategoryMapper();

    @Test
    void aCategoryLeftOutOfTheChartsSaysSo() {
        FinanceCategory category = new FinanceCategory();
        category.setId(96L);
        category.setName("Ajuste de saldo");
        category.setType(CategoryType.EXPENSE);
        category.setExcludedFromCharts(true);

        assertThat(mapper.toResponseDTO(category).excludedFromCharts()).isTrue();
    }
}

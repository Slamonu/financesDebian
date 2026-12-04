package pt.finances.management.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import pt.finances.management.enums.CategoryType;

@Getter
@Setter
public class CategoryRequestDTO {

    @NotBlank
    @Size(max = 100)
    private String name;

    @NotNull
    private CategoryType type;

    private Long parentCategoryId;

    /** Null keeps the current value on update; a new category is in the charts unless this is true. */
    private Boolean excludedFromCharts;
}

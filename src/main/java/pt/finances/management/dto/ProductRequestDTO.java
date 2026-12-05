package pt.finances.management.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class ProductRequestDTO {

    @NotBlank
    @Size(max = 255)
    private String name;

    @NotNull
    private Long categoryId;

    @NotNull
    private Long unitId;

    @DecimalMin(value = "0.0000", inclusive = false)
    @Digits(integer = 15, fraction = 4)
    private BigDecimal defaultUnitPrice;

    @Size(max = 255)
    private String notes;
}

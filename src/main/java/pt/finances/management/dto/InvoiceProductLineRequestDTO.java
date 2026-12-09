package pt.finances.management.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class InvoiceProductLineRequestDTO {

    private Long productId;

    @NotBlank
    @Size(max = 255)
    private String name;

    @DecimalMin(value = "0.0000", inclusive = false)
    @Digits(integer = 15, fraction = 4)
    private BigDecimal quantity;

    @Size(max = 50)
    private String unit;

    @DecimalMin(value = "0.0000", inclusive = false)
    @Digits(integer = 15, fraction = 4)
    private BigDecimal unitPrice;

    @DecimalMin(value = "0.00")
    @Digits(integer = 17, fraction = 2)
    private BigDecimal discountAmount;

    @DecimalMin(value = "0.00")
    @Digits(integer = 17, fraction = 2)
    private BigDecimal totalPrice;

    @Size(max = 255)
    private String notes;

    /** The line text as read from the invoice, when the line came from an import draft (#111). */
    @Size(max = 255)
    private String sourceName;
}

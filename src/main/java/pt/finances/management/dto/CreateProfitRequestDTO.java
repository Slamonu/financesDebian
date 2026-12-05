package pt.finances.management.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;

@Getter
@Setter
public class CreateProfitRequestDTO {

    private static final Set<String> OWNERSHIP_FIELDS = Set.of(
            "userid",
            "user_id",
            "user",
            "ownerid",
            "owner_id",
            "username",
            "email"
    );

    @NotNull
    @DecimalMin(value = "0.00", inclusive = false)
    @Digits(integer = 17, fraction = 2)
    private BigDecimal amount;

    @NotNull
    private LocalDate date;

    @NotBlank
    @Size(max = 100)
    private String category;

    @Size(max = 255)
    private String description;

    private Long categoryId;

    /** A member of the shared account; null means the signed-in user on create and "unchanged" on update (#94). */
    private Long personId;

    @JsonAnySetter
    public void handleUnknownField(String fieldName, Object value) {
        if (OWNERSHIP_FIELDS.contains(fieldName.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Ownership fields are not accepted");
        }
    }
}

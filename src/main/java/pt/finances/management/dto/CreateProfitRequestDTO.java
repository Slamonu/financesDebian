package pt.finances.management.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

    @Size(max = 255)
    private String description;

    /** Required (checked by the service, "Choose a category"); a name sent as {@code category} is ignored (#52). */
    private Long categoryId;

    /** A member of the shared account; null means the signed-in user on create and "unchanged" on update (#94). */
    private Long personId;

    /**
     * Optional UUID the client makes for this new record. A create whose id the account already used returns the
     * record it created instead of saving another one (#101, INV-LED-23). Ignored on update.
     */
    @Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}", message = "must be a UUID")
    private String clientRequestId;

    @JsonAnySetter
    public void handleUnknownField(String fieldName, Object value) {
        if (OWNERSHIP_FIELDS.contains(fieldName.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Ownership fields are not accepted");
        }
    }
}

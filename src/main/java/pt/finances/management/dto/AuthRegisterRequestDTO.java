package pt.finances.management.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Locale;
import java.util.Set;

public record AuthRegisterRequestDTO(
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 8, max = 128) String password,
        @Size(max = 100) String inviteToken
) {

    /** Registration without an invite: the new user owns a new account. */
    public AuthRegisterRequestDTO(String name, String email, String password) {
        this(name, email, password, null);
    }

    private static final Set<String> FORBIDDEN_FIELDS = Set.of("role", "roles", "authority", "authorities", "admin");

    @JsonAnySetter
    public void handleUnknownField(String fieldName, Object value) {
        if (FORBIDDEN_FIELDS.contains(fieldName.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Role fields are not accepted");
        }
    }
}

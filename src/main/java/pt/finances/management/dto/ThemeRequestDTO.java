package pt.finances.management.dto;

import jakarta.validation.constraints.NotNull;
import pt.finances.management.enums.ThemePreference;

/** The signed-in user's new theme (#105); any value other than SYSTEM, LIGHT or DARK is a malformed request. */
public record ThemeRequestDTO(
        @NotNull(message = "Choose a theme")
        ThemePreference theme
) {
}

package pt.finances.management.dto;

import pt.finances.management.enums.ThemePreference;

/**
 * {@code accountOwner} is true when this user owns their (possibly shared) account (#94); {@code theme} is this
 * user's own theme (#105).
 */
public record UserResponseDTO(
        Long id,
        String name,
        String email,
        String role,
        boolean accountOwner,
        ThemePreference theme
) {
}

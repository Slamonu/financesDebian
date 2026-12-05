package pt.finances.management.dto;

/** {@code accountOwner} is true when this user owns their (possibly shared) account (#94). */
public record UserResponseDTO(
        Long id,
        String name,
        String email,
        String role,
        boolean accountOwner
) {
}

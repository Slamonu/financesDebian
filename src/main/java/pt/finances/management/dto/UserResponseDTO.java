package pt.finances.management.dto;

public record UserResponseDTO(
        Long id,
        String name,
        String email,
        String role
) {
}

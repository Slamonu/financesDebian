package pt.finances.management.dto;

public record AuthenticationResponseDTO(
        String accessToken,
        String tokenType,
        UserResponseDTO user
) {
}

package pt.finances.management.dto;

/** A member of the signed-in user's shared account (#94). {@code you} marks the signed-in user. */
public record AccountMemberDTO(
        Long id,
        String name,
        String email,
        boolean accountOwner,
        boolean you
) {
}

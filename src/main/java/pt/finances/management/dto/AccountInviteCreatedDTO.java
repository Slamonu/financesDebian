package pt.finances.management.dto;

import java.time.Instant;

/** A new invite. The token is returned only here; the link to share is {@code /login?invite=<token>} (#94). */
public record AccountInviteCreatedDTO(
        Long id,
        String token,
        Instant createdAt,
        Instant expiresAt
) {
}

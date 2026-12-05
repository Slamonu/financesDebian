package pt.finances.management.dto;

import java.time.Instant;

/** A pending invite to the shared account (#94). The token is never shown again after creation. */
public record AccountInviteDTO(
        Long id,
        Instant createdAt,
        Instant expiresAt
) {
}

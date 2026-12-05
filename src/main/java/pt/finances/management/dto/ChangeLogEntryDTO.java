package pt.finances.management.dto;

import pt.finances.management.enums.ChangeAction;
import pt.finances.management.enums.ChangeEntityType;

import java.time.Instant;
import java.util.List;

/** One change-history entry (#94). */
public record ChangeLogEntryDTO(
        Long id,
        Instant occurredAt,
        ChangeAction action,
        ChangeEntityType entityType,
        Long entityId,
        String entityLabel,
        Long actorId,
        String actorName,
        List<FieldChangeDTO> changes
) {
}

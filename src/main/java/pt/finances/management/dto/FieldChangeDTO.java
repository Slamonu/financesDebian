package pt.finances.management.dto;

/** One field of a change-history entry: its value before and after, as display text (null = empty). */
public record FieldChangeDTO(
        String field,
        String before,
        String after
) {
}

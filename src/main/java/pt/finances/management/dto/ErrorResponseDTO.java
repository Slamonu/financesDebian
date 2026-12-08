package pt.finances.management.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

public record ErrorResponseDTO(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        /* Only for errors a client is expected to handle, e.g. POSSIBLE_DUPLICATE_EXPENSE (#100); left out otherwise. */
        @JsonInclude(JsonInclude.Include.NON_NULL) String code
) {

    public ErrorResponseDTO(Instant timestamp, int status, String error, String message, String path) {
        this(timestamp, status, error, message, path, null);
    }
}

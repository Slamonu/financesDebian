package pt.finances.management.invoice.processing;

import java.util.List;
import java.util.Optional;

public record LocalLlmExtractionResponse(
        Optional<InvoiceDraft> draft,
        String status,
        List<String> warnings
) {
    public LocalLlmExtractionResponse {
        draft = draft == null ? Optional.empty() : draft;
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public static LocalLlmExtractionResponse skipped(String reason) {
        return new LocalLlmExtractionResponse(Optional.empty(), reason, List.of());
    }
}

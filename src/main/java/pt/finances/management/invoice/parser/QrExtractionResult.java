package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.ExtractionWarning;

import java.util.List;

public record QrExtractionResult(
        String rawText,
        String status,
        List<CandidateValue> candidates,
        List<ExtractionWarning> warnings
) {
    public QrExtractionResult {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}

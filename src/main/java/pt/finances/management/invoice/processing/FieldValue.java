package pt.finances.management.invoice.processing;

import pt.finances.management.invoice.model.EvidenceSource;

import java.util.List;

public record FieldValue<T>(
        T value,
        FieldConfidence confidence,
        List<EvidenceSource> sources,
        List<String> evidence,
        List<String> warnings
) {
    public FieldValue {
        confidence = confidence == null ? FieldConfidence.UNKNOWN : confidence;
        sources = sources == null ? List.of() : List.copyOf(sources);
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public static <T> FieldValue<T> empty() {
        return new FieldValue<>(null, FieldConfidence.UNKNOWN, List.of(), List.of(), List.of());
    }

    public boolean present() {
        return value != null;
    }
}

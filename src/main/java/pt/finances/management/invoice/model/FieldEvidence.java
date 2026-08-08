package pt.finances.management.invoice.model;

import java.util.List;

public record FieldEvidence(
        String fieldPath,
        List<String> evidenceIds,
        EvidenceSource source,
        double confidence
) {
    public FieldEvidence {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}

package pt.finances.management.invoice.model;

import java.util.List;

public record RowClassification(
        String rowId,
        RowRole role,
        double confidence,
        double score,
        List<String> positiveSignals,
        List<String> negativeSignals,
        List<AlternativeRole> alternativeCandidateRoles,
        List<String> evidenceIds
) {
    public RowClassification {
        positiveSignals = positiveSignals == null ? List.of() : List.copyOf(positiveSignals);
        negativeSignals = negativeSignals == null ? List.of() : List.copyOf(negativeSignals);
        alternativeCandidateRoles = alternativeCandidateRoles == null ? List.of() : List.copyOf(alternativeCandidateRoles);
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}

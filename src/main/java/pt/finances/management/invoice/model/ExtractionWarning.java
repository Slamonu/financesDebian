package pt.finances.management.invoice.model;

import java.util.List;

public record ExtractionWarning(
        WarningCode code,
        WarningSeverity severity,
        String path,
        String message,
        List<String> evidenceIds,
        String reviewAction
) {
    public ExtractionWarning {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}

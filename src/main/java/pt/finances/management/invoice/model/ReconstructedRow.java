package pt.finances.management.invoice.model;

import java.util.List;

public record ReconstructedRow(
        String id,
        int page,
        int index,
        String rawText,
        String normalizedText,
        double x,
        double y,
        double width,
        double height,
        double sourceConfidence,
        List<String> tokenIds
) {
    public ReconstructedRow {
        tokenIds = tokenIds == null ? List.of() : List.copyOf(tokenIds);
    }
}

package pt.finances.management.invoice.model;

import java.util.List;

public record VisualLine(
        String id,
        int page,
        String text,
        double x,
        double y,
        double width,
        double height,
        double sourceConfidence,
        EvidenceSource source,
        List<String> tokenIds
) {
    public VisualLine {
        tokenIds = tokenIds == null ? List.of() : List.copyOf(tokenIds);
    }
}

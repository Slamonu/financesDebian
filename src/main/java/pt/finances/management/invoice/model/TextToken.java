package pt.finances.management.invoice.model;

public record TextToken(
        String id,
        int page,
        String text,
        double x,
        double y,
        double width,
        double height,
        double sourceConfidence,
        EvidenceSource source
) {
}

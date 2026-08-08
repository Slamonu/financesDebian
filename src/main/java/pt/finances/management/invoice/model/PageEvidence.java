package pt.finances.management.invoice.model;

public record PageEvidence(
        int page,
        double width,
        double height,
        EvidenceSource source
) {
}

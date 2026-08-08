package pt.finances.management.invoice.model;

import java.util.List;

public record ConfidenceScore(
        double confidence,
        List<String> reasons
) {
    public ConfidenceScore {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}

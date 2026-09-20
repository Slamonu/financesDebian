package pt.finances.management.invoice.model;

import java.util.List;

public record ReviewField(
        String path,
        ReviewFieldState state,
        String value,
        double confidence,
        SuggestionSource source,
        List<String> evidenceIds,
        List<String> reasons
) {
    public ReviewField {
        state = state == null ? ReviewFieldState.UNKNOWN : state;
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}

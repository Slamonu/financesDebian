package pt.finances.management.invoice.model;

import java.util.List;

public record ReviewedFieldValue(
        String path,
        String value,
        ReviewFieldState state,
        SuggestionSource source,
        FieldSuggestion originalSuggestion,
        List<String> evidenceIds,
        List<String> reasons
) {
    public ReviewedFieldValue {
        state = state == null ? ReviewFieldState.USER_CONFIRMED : state;
        source = source == null ? SuggestionSource.USER_CONFIRMED : source;
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}

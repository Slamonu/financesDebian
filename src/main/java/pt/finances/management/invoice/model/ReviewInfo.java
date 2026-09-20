package pt.finances.management.invoice.model;

import java.util.List;

public record ReviewInfo(
        ReviewState state,
        boolean required,
        List<String> reasons,
        List<String> suggestedActions,
        List<ReviewField> fields,
        List<FieldSuggestion> suggestions
) {
    public ReviewInfo {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        suggestedActions = suggestedActions == null ? List.of() : List.copyOf(suggestedActions);
        fields = fields == null ? List.of() : List.copyOf(fields);
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
    }

    public ReviewInfo(ReviewState state,
                      boolean required,
                      List<String> reasons,
                      List<String> suggestedActions) {
        this(state, required, reasons, suggestedActions, List.of(), List.of());
    }
}

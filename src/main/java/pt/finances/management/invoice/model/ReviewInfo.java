package pt.finances.management.invoice.model;

import java.util.List;

public record ReviewInfo(
        ReviewState state,
        boolean required,
        List<String> reasons,
        List<String> suggestedActions
) {
    public ReviewInfo {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        suggestedActions = suggestedActions == null ? List.of() : List.copyOf(suggestedActions);
    }
}

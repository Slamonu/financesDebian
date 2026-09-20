package pt.finances.management.invoice.model;

import java.util.ArrayList;
import java.util.List;

public record FieldSuggestion(
        String path,
        String value,
        String normalizedValue,
        double confidence,
        SuggestionSource source,
        List<String> evidenceIds,
        List<String> reasons
) {
    public FieldSuggestion {
        source = source == null ? SuggestionSource.OCR : source;
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public ReviewedFieldValue accept(String reviewedValue) {
        List<String> reviewedReasons = new ArrayList<>(reasons);
        reviewedReasons.add("USER_ACCEPTED_REVIEW_SUGGESTION");
        return new ReviewedFieldValue(
                path,
                reviewedValue == null || reviewedValue.isBlank() ? value : reviewedValue,
                ReviewFieldState.USER_CONFIRMED,
                SuggestionSource.USER_CONFIRMED,
                this,
                evidenceIds,
                reviewedReasons
        );
    }
}

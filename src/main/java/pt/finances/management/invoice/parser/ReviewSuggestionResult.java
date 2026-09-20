package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.FieldSuggestion;
import pt.finances.management.invoice.model.ReviewField;

import java.util.List;

record ReviewSuggestionResult(
        List<ReviewField> fields,
        List<FieldSuggestion> suggestions
) {
    ReviewSuggestionResult {
        fields = fields == null ? List.of() : List.copyOf(fields);
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
    }
}

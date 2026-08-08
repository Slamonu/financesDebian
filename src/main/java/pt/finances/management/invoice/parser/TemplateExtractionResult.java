package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.LineItem;

import java.util.List;

public record TemplateExtractionResult(
        List<CandidateValue> candidates,
        List<LineItem> lineItems,
        List<ExtractionWarning> warnings
) {
    public TemplateExtractionResult {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}

package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.LineItem;

import java.util.List;

record LineItemFinancialReconstructionResult(
        List<LineItem> lineItems,
        List<Adjustment> adjustments,
        List<CandidateValue> candidates
) {
    LineItemFinancialReconstructionResult {
        lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        adjustments = adjustments == null ? List.of() : List.copyOf(adjustments);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }
}

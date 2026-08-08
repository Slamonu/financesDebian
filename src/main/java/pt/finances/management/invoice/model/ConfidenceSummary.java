package pt.finances.management.invoice.model;

public record ConfidenceSummary(
        ConfidenceScore criticalFields,
        ConfidenceScore amounts,
        ConfidenceScore lineItems,
        ConfidenceScore payment,
        ConfidenceScore classification,
        ConfidenceScore overall
) {
}

package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;

public record TaxBreakdown(
        String jurisdiction,
        String rateType,
        BigDecimal rate,
        BigDecimal taxableBase,
        BigDecimal taxAmount,
        double confidence,
        List<String> evidenceIds
) {
    public TaxBreakdown {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}

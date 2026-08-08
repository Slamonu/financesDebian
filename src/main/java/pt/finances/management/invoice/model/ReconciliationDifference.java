package pt.finances.management.invoice.model;

import java.math.BigDecimal;

public record ReconciliationDifference(
        String rule,
        String path,
        BigDecimal expected,
        BigDecimal actual,
        BigDecimal difference
) {
}

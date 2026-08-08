package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;

public record ReconciliationCheck(
        String code,
        ReconciliationCheckStatus status,
        BigDecimal expected,
        BigDecimal actual,
        BigDecimal difference,
        BigDecimal tolerance,
        List<String> evidenceIds,
        List<String> reasons
) {
    public ReconciliationCheck {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}

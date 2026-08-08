package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;

public record Payment(
        String id,
        String type,
        String status,
        BigDecimal amount,
        String cardNetwork,
        String cardLastFourDigits,
        String authorizationReference,
        double confidence,
        List<String> evidenceIds
) {
    public Payment {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}

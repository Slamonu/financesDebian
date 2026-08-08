package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;

public record PaymentInstruction(
        String id,
        String type,
        String entity,
        String reference,
        BigDecimal amount,
        String status,
        double confidence,
        List<String> evidenceIds
) {
    public PaymentInstruction {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}

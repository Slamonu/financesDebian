package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;

public record Adjustment(
        String id,
        String type,
        String description,
        BigDecimal amount,
        double confidence,
        List<String> evidenceIds,
        String appliesToLineItemId,
        EvidenceSource amountSource,
        double amountConfidence,
        List<String> reasons
) {
    public Adjustment {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        amountSource = amountSource == null ? EvidenceSource.OCR : amountSource;
        amountConfidence = amountConfidence <= 0.0 ? confidence : amountConfidence;
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public Adjustment(String id,
                      String type,
                      String description,
                      BigDecimal amount,
                      double confidence,
                      List<String> evidenceIds) {
        this(id, type, description, amount, confidence, evidenceIds, null, EvidenceSource.OCR, confidence, List.of());
    }
}

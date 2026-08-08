package pt.finances.management.invoice.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record LineItem(
        String id,
        String type,
        String name,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal netAmount,
        BigDecimal taxAmount,
        BigDecimal grossAmount,
        BigDecimal printedLineTotal,
        BigDecimal taxRate,
        String category,
        double confidence,
        List<String> evidenceIds,
        String transactionDate,
        String transactionTime,
        String rawDescription,
        String displayName,
        String semanticProductType,
        BigDecimal preDiscountAmount,
        BigDecimal discountAmount,
        BigDecimal finalAmount,
        Map<String, Double> fieldConfidences,
        List<String> reconstructionReasons
) {
    public LineItem {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        fieldConfidences = fieldConfidences == null ? Map.of() : Map.copyOf(fieldConfidences);
        reconstructionReasons = reconstructionReasons == null ? List.of() : List.copyOf(reconstructionReasons);
    }

    public LineItem(String id,
                    String type,
                    String name,
                    BigDecimal quantity,
                    String unit,
                    BigDecimal unitPrice,
                    BigDecimal netAmount,
                    BigDecimal taxAmount,
                    BigDecimal grossAmount,
                    BigDecimal printedLineTotal,
                    BigDecimal taxRate,
                    String category,
                    double confidence,
                    List<String> evidenceIds,
                    String transactionDate,
                    String transactionTime) {
        this(
                id,
                type,
                name,
                quantity,
                unit,
                unitPrice,
                netAmount,
                taxAmount,
                grossAmount,
                printedLineTotal,
                taxRate,
                category,
                confidence,
                evidenceIds,
                transactionDate,
                transactionTime,
                name,
                null,
                null,
                null,
                null,
                null,
                Map.of(),
                List.of()
        );
    }
}

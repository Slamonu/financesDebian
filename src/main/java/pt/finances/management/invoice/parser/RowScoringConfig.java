package pt.finances.management.invoice.parser;

public record RowScoringConfig(
        double insideLikelyItemRegion,
        double stableAmountColumn,
        double quantityUnitPriceRelation,
        double repeatedRowStructure,
        double contributesToSubtotal,
        double productVocabulary,
        double merchantTemplateMatch,
        double datedTransaction,
        double descriptionBeforeAmount,
        double totalVocabularyPenalty,
        double paymentVocabularyPenalty,
        double taxVocabularyPenalty,
        double fiscalOrLegalVocabularyPenalty,
        double afterGrandTotalPenalty,
        double lowOcrQualityPenalty,
        double inconsistentColumnsPenalty,
        double strongItemThreshold,
        double ambiguousItemThreshold
) {
    public static RowScoringConfig defaults() {
        return new RowScoringConfig(
                2.0,
                1.5,
                1.5,
                1.0,
                1.0,
                0.8,
                1.5,
                1.5,
                1.0,
                -3.0,
                -3.0,
                -2.5,
                -2.0,
                -1.5,
                -1.5,
                -1.0,
                2.7,
                1.4
        );
    }
}

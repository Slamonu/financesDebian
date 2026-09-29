package pt.finances.management.invoice.processing;

public record LocalLlmExtractionContext(
        String sourceText,
        FiscalExtractionResult fiscal,
        MerchantIdentity merchant
) {
}

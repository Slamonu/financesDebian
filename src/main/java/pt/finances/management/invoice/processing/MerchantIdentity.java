package pt.finances.management.invoice.processing;

public record MerchantIdentity(
        String name,
        String nif,
        FieldConfidence confidence,
        String recognitionMethod
) {
}

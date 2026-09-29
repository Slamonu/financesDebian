package pt.finances.management.invoice.processing;

public interface LocalInvoiceExtractionClient {
    LocalLlmExtractionResponse extract(LocalLlmExtractionContext context);
}

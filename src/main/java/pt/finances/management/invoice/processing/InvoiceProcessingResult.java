package pt.finances.management.invoice.processing;

import pt.finances.management.invoice.model.InvoiceExtractionResult;

import java.time.Instant;
import java.util.List;

public record InvoiceProcessingResult(
        String schemaVersion,
        Instant processedAt,
        String filename,
        AutomationDecision status,
        InvoiceDraft draft,
        InvoiceValidationSummary validation,
        MerchantIdentity merchant,
        FiscalExtractionResult fiscal,
        InvoiceExtractionResult extraction,
        List<String> warnings
) {
    public InvoiceProcessingResult {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}

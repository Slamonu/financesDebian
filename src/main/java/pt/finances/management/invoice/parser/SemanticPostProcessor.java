package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.DocumentEvidence;
import pt.finances.management.invoice.model.InvoiceExtractionResult;

public interface SemanticPostProcessor {
    InvoiceExtractionResult refine(DocumentEvidence evidence, InvoiceExtractionResult deterministicResult);
}

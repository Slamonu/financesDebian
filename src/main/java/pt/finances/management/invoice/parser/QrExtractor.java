package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.DocumentEvidence;

public interface QrExtractor {
    QrExtractionResult extract(DocumentEvidence evidence);
}

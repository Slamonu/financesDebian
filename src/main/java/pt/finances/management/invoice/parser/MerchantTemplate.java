package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.DocumentEvidence;

public interface MerchantTemplate {
    boolean supports(DocumentEvidence evidence);

    TemplateExtractionResult extract(DocumentEvidence evidence);
}

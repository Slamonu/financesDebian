package pt.finances.management.invoice.processing;

import org.springframework.stereotype.Service;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.parser.PortugueseNifValidator;

@Service
public class MerchantRecognitionService {

    private final PortugueseNifValidator nifValidator = new PortugueseNifValidator();

    public MerchantIdentity recognize(InvoiceDraft draft, InvoiceExtractionResult extraction, FiscalExtractionResult fiscal) {
        String nif = firstNonBlank(value(draft.merchantNif()), fiscal.merchantNif(),
                extraction.fiscal() == null ? null : extraction.fiscal().issuerNif(),
                extraction.merchant() == null ? null : extraction.merchant().nif());
        String name = firstNonBlank(value(draft.merchantName()), extraction.merchant() == null ? null : extraction.merchant().name());

        if (nif != null && nifValidator.isValid(nif)) {
            return new MerchantIdentity(name, nif, FieldConfidence.HIGH, "VALID_PORTUGUESE_NIF");
        }
        if (nif != null) {
            return new MerchantIdentity(name, nif, FieldConfidence.MEDIUM, "NIF_PATTERN");
        }
        if (name != null) {
            return new MerchantIdentity(name, null, FieldConfidence.MEDIUM, "MERCHANT_NAME");
        }
        return new MerchantIdentity(null, null, FieldConfidence.UNKNOWN, "NOT_RECOGNIZED");
    }

    private String value(FieldValue<String> field) {
        return field == null ? null : field.value();
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}

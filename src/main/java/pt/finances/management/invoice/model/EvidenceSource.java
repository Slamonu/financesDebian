package pt.finances.management.invoice.model;

public enum EvidenceSource {
    NATIVE_PDF_TEXT,
    OCR,
    QR,
    ATCUD,
    MERCHANT_TEMPLATE,
    LOCAL_LLM,
    DERIVED,
    USER_CORRECTION
}

package pt.finances.management.invoice.model;

public enum ReviewState {
    EXTRACTED,
    NEEDS_REVIEW,
    READY_FOR_IMPORT,
    APPROVED,
    CORRECTED,
    IMPORTED,
    REJECTED
}

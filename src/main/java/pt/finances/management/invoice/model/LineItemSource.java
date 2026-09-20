package pt.finances.management.invoice.model;

public enum LineItemSource {
    EXTRACTED,
    USER_CONFIRMED,
    USER_CORRECTED,
    MANUALLY_ENTERED,
    USER_REJECTED
}

package pt.finances.management.invoice.model;

public enum RowRole {
    MERCHANT_HEADER,
    CUSTOMER_METADATA,
    DOCUMENT_METADATA,
    ITEM_TABLE_HEADER,
    ITEM,
    DISCOUNT,
    FEE,
    SUBTOTAL,
    TAX_SUMMARY,
    TOTAL,
    PAYMENT,
    PAYMENT_INSTRUCTION,
    FISCAL_METADATA,
    FUEL_METADATA,
    LEGAL_FOOTER,
    NOISE,
    UNKNOWN
}

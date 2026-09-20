package pt.finances.management.invoice.ocr;

public enum RegionPurpose {
    ITEM_BLOCK,
    ITEM_ROW,
    ITEM_DESCRIPTION,
    ITEM_QUANTITY,
    ITEM_UNIT,
    ITEM_UNIT_PRICE,
    ITEM_AMOUNT,
    DISCOUNT_ROW,
    DISCOUNT_AMOUNT,
    TOTAL_ROW,
    TAX_TABLE,
    DOCUMENT_IDENTITY;

    public boolean numericOnly() {
        return switch (this) {
            case ITEM_QUANTITY, ITEM_UNIT_PRICE, ITEM_AMOUNT, DISCOUNT_AMOUNT -> true;
            default -> false;
        };
    }

    public boolean itemRelated() {
        return switch (this) {
            case ITEM_BLOCK, ITEM_ROW, ITEM_DESCRIPTION, ITEM_QUANTITY, ITEM_UNIT, ITEM_UNIT_PRICE, ITEM_AMOUNT -> true;
            default -> false;
        };
    }

    public boolean discountRelated() {
        return this == DISCOUNT_ROW || this == DISCOUNT_AMOUNT;
    }
}

package pt.finances.management.enums;

import lombok.Getter;

@Getter
public enum PaymentMethodEnum {
    CASH(1),
    DEBIT_CARD(2),
    MEAL_CARD(3);

    private int codeId;

    PaymentMethodEnum(int codeId) {
        this.codeId = codeId;
    }

    public static PaymentMethodEnum fromCode(int code) {
        for (PaymentMethodEnum type : values()) {
            if (type.codeId == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("Invalid Payment Method code: " + code);
    }
}

package pt.finances.management.enums;

import lombok.Getter;

@Getter
public enum FinanceTypeEnum {
    EXPENSE(1),
    INCOME(2);

    private final int codeId;

    FinanceTypeEnum(int codeId) {
        this.codeId = codeId;
    }

    public static FinanceTypeEnum fromCode(int code) {
        for (FinanceTypeEnum type : values()) {
            if (type.codeId == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("Invalid Finance Type code: " + code);
    }
}

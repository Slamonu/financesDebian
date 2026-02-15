package pt.finances.management.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import pt.finances.management.enums.FinanceTypeEnum;

@Converter(autoApply = true)
public class FinanceTypeConverter
        implements AttributeConverter<FinanceTypeEnum, Integer> {

    @Override
    public Integer convertToDatabaseColumn(FinanceTypeEnum attribute) {
        if (attribute == null) return null;
        return attribute.getCodeId();
    }

    @Override
    public FinanceTypeEnum convertToEntityAttribute(Integer dbData) {
        if (dbData == null) return null;
        return FinanceTypeEnum.fromCode(dbData);
    }
}

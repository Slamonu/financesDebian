package pt.finances.management.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import pt.finances.management.enums.PaymentMethodEnum;

@Converter(autoApply = true)
public class PaymentMethodConverter
        implements AttributeConverter<PaymentMethodEnum, Integer> {

    @Override
    public Integer convertToDatabaseColumn(PaymentMethodEnum attribute) {
        if (attribute == null) return null;
        return attribute.getCodeId();
    }

    @Override
    public PaymentMethodEnum convertToEntityAttribute(Integer dbData) {
        if (dbData == null) return null;
        return PaymentMethodEnum.fromCode(dbData);
    }
}

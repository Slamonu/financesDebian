package pt.finances.management.invoice.processing;

import java.math.BigDecimal;

public record InvoiceDraftLineItem(
        FieldValue<String> description,
        FieldValue<String> productCode,
        FieldValue<BigDecimal> quantity,
        FieldValue<BigDecimal> unitPrice,
        FieldValue<BigDecimal> discount,
        FieldValue<BigDecimal> vatRate,
        FieldValue<BigDecimal> vatAmount,
        FieldValue<BigDecimal> lineTotal
) {
}
